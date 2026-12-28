import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'package:flutter/services.dart';
import '../core/dossier/models.dart';

class Device {
  static const channel = MethodChannel('tracefile/device');
  static Future<String?> action(String op, [Json? data]) =>
      channel.invokeMethod<String>(op, data);
  static Future<Json> read(String name) async {
    final data = await action('load', {'id': name});
    return data == null ? {} : object(jsonDecode(data));
  }

  static Future<void> save(String name, Json? value) async {
    await action('save', {
      'id': name,
      'data': value == null ? null : jsonEncode(value),
    });
  }
}

bool isAdult(DateTime birth, DateTime today) {
  final date = DateTime(today.year - 18, today.month, 1);
  final end = DateTime(date.year, date.month + 1, 0);
  final cutoff = DateTime(date.year, date.month, today.day.clamp(1, end.day));
  return birth.year >= 1900 && !birth.isAfter(cutoff);
}

class ApiError implements Exception {
  final int status;
  final String message;
  ApiError(this.status, this.message);
  @override
  String toString() => message;
}

String friendly(Object e) {
  if (e is FormatException) return e.message;
  if (e is ApiError) return e.message;
  if (e is PlatformException) return e.message ?? 'Device action unavailable.';
  if (e is IOException || e is TimeoutException)
    return 'Connection unavailable. Check your network and try again.';
  return 'Could not complete the action. Confirm your setup and try again.';
}

class Backend {
  String base = '', key = '';
  Json session = {};
  String get id => session['user']?['id'] ?? '';
  String get email => session['user']?['email'] ?? '';
  String get owner => '$base/$id';
  bool get configured => base.isNotEmpty && key.isNotEmpty;
  Future<void> boot() async {
    final cfg = await Device.read('config');
    base = cfg['url'] ?? const String.fromEnvironment('SUPABASE_URL');
    key =
        cfg['key'] ?? const String.fromEnvironment('SUPABASE_PUBLISHABLE_KEY');
    if (configured) {
      validate(base, key);
      session = await Device.read('session/$base');
    }
  }

  void validate(String url, String token) {
    require(
      RegExp(r'^https://[a-z0-9-]+\.supabase\.co$').hasMatch(url),
      'Use your project URL ending in .supabase.co.',
    );
    bool ok = RegExp(r'^sb_publishable_[a-zA-Z0-9_-]{12,}$').hasMatch(token);
    if (!ok && token.split('.').length == 3) {
      try {
        ok =
            object(
              jsonDecode(
                utf8.decode(
                  base64Url.decode(base64Url.normalize(token.split('.')[1])),
                ),
              ),
            )['role'] ==
            'anon';
      } catch (_) {}
    }
    require(
      ok,
      'Use only a public publishable or legacy anon key. Never a secret or service key.',
    );
  }

  Future<void> setup(String url, String token) async {
    url = url.trim().replaceFirst(RegExp(r'/$'), '').toLowerCase();
    token = token.trim();
    validate(url, token);
    final next = Backend()
      ..base = url
      ..key = token;
    await next.verifySettings();
    await Device.save('config', {'url': url, 'key': token});
    base = url;
    key = token;
    session = {};
  }

  Future<dynamic> request(
    String path,
    Json? body, {
    bool auth = true,
    bool retry = true,
  }) async {
    final client = HttpClient()..connectionTimeout = const Duration(seconds: 9);
    try {
      final req = await client
          .openUrl(body == null ? 'GET' : 'POST', Uri.parse(base + path))
          .timeout(const Duration(seconds: 12));
      req.followRedirects = false;
      req.headers.set('apikey', key);
      req.headers.contentType = ContentType.json;
      if (auth) {
        require(session['access_token'] != null, 'Sign in again.');
        req.headers.set('Authorization', 'Bearer ' + session['access_token']);
      }
      if (body != null) req.add(utf8.encode(jsonEncode(body)));
      final response = await req.close().timeout(const Duration(seconds: 28));
      final raw = await utf8.decoder
          .bind(response)
          .join()
          .timeout(const Duration(seconds: 10));
      final code = response.statusCode;
      if (code == 401 && auth && retry && session['refresh_token'] != null) {
        await _accept(
          await request('/auth/v1/token?grant_type=refresh_token', {
            'refresh_token': session['refresh_token'],
          }, auth: false),
        );
        return request(path, body, retry: false);
      }
      if (code < 200 || code >= 300) {
        if (path.contains('grant_type=refresh_token') &&
            (code == 400 || code == 401 || code == 403)) {
          throw ApiError(401, 'Your session ended. Sign in again.');
        }
        final String msg;
        if (code == 429) {
          msg = 'Too many requests. Please wait and retry.';
        } else if (path.startsWith('/functions/')) {
          msg =
              'Worker service unavailable. Check provider settings or use Open Mail.';
        } else if (path.startsWith('/auth/')) {
          msg = 'Check the project, email verification and sign-in details.';
        } else if (code == 404) {
          msg = 'Tracefile’s database migration is missing.';
        } else {
          msg = 'The server declined the request. Refresh access and retry.';
        }
        throw ApiError(code, msg);
      }
      return raw.trim().isEmpty ? null : jsonDecode(raw);
    } finally {
      client.close(force: true);
    }
  }

  Future<void> _accept(dynamic raw) async {
    final data = object(raw);
    require(
      data['access_token'] is String &&
          data['refresh_token'] is String &&
          data['user']?['id'] != null,
      'A verified sign-in is required.',
    );
    await Device.save('session/$base', data);
    session = data;
  }

  Future<void> verifySettings() async {
    final settings = object(
      await request('/auth/v1/settings', null, auth: false),
    );
    require(
      settings['mailer_autoconfirm'] == false,
      'Enable email confirmation in Supabase Auth before connecting.',
    );
  }

  Future<void> resend(String email) async {
    require(email.trim().contains('@'), 'Enter your email address.');
    await request('/auth/v1/resend', {
      'type': 'signup',
      'email': email.trim(),
    }, auth: false);
  }

  Future<bool> login(String mail, String pass, bool register) async {
    require(
      mail.contains('@') && pass.length >= 8,
      'Enter your email and a password with at least 8 characters.',
    );
    await verifySettings();
    final data = object(
      await request(
        register ? '/auth/v1/signup' : '/auth/v1/token?grant_type=password',
        {'email': mail.trim(), 'password': pass},
        auth: false,
      ),
    );
    if (register && data['access_token'] == null) return false;
    await _accept(data);
    return true;
  }

  Future<void> logout() async {
    try {
      if (id.isNotEmpty)
        await request(
          '/auth/v1/logout?scope=local',
          {},
          retry: false,
        ).timeout(const Duration(seconds: 4));
    } catch (_) {}
    await Device.save('session/$base', null);
    session = {};
  }

  Future<dynamic> rpc(String name, [Json params = const {}]) =>
      request('/rest/v1/rpc/tf_$name', params);
  Future<Json> worker(Json body) async =>
      object(await request('/functions/v1/trace-worker', body));
}
