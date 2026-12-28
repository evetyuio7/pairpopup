import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../core/dossier/models.dart';
import '../store.dart';

const mint = Color(0xff70f2ce),
    violet = Color(0xffb7a4ff),
    muted = Color(0xffa0acb8),
    ink = Color(0xff0f1318),
    line = Color(0xff242c32),
    amber = Color(0xffffca79),
    red = Color(0xffff9698);
const colorByStatus = {
  'verified': mint,
  'probable': amber,
  'lead': muted,
  'low_credibility': red,
  'contradicted': Color(0xffff799d),
  'approved': mint,
  'ready_for_summary': mint,
  'completed': mint,
  'blocked': red,
  'waiting_for_muse': violet,
};
String label(String s) => s.replaceAll('_', ' ');
const gap = SizedBox(height: 14), small = SizedBox(height: 7);
Widget title(String text, [double size = 21]) => Text(
  text,
  style: TextStyle(
    fontSize: size,
    fontWeight: FontWeight.w600,
    letterSpacing: -.55,
    height: 1.22,
  ),
);
Widget note(String text, [Color color = muted]) =>
    Text(text, style: TextStyle(color: color, fontSize: 13, height: 1.45));
Widget over(String s, [Color color = mint]) => Text(
  s.toUpperCase(),
  style: TextStyle(
    fontWeight: FontWeight.w700,
    fontSize: 10.5,
    letterSpacing: 1.6,
    color: color,
  ),
);
Widget box(
  List<Widget> parts, {
  Color? accent,
  VoidCallback? tap,
  EdgeInsets? pad,
}) => Container(
  decoration: BoxDecoration(
    gradient: LinearGradient(
      colors: [accent?.withValues(alpha: .13) ?? ink, ink],
      begin: Alignment.topLeft,
      end: Alignment.bottomRight,
    ),
    borderRadius: BorderRadius.circular(21),
    border: Border.all(color: accent?.withValues(alpha: .32) ?? line),
  ),
  child: Material(
    color: Colors.transparent,
    child: InkWell(
      onTap: tap,
      borderRadius: BorderRadius.circular(21),
      child: Padding(
        padding: pad ?? const EdgeInsets.all(17),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          mainAxisSize: MainAxisSize.min,
          children: parts,
        ),
      ),
    ),
  ),
);
Widget pill(String text, [Color? c]) {
  final color = c ?? colorByStatus[text] ?? muted;
  return Container(
    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
    decoration: BoxDecoration(
      color: color.withValues(alpha: .11),
      borderRadius: BorderRadius.circular(25),
    ),
    child: Text(
      label(text),
      style: TextStyle(fontSize: 12, color: color, fontWeight: FontWeight.w600),
    ),
  );
}

Widget act(
  String name,
  IconData icon,
  VoidCallback? tap, {
  bool prominent = false,
}) => prominent
    ? FilledButton.icon(
        onPressed: tap,
        icon: Icon(icon, size: 19),
        label: Text(name),
      )
    : OutlinedButton.icon(
        onPressed: tap,
        icon: Icon(icon, size: 18),
        label: Text(name),
      );
Widget actions(List<Widget> items) => Wrap(
  spacing: 9,
  runSpacing: 8,
  crossAxisAlignment: WrapCrossAlignment.center,
  children: items,
);
Widget feed(List<Widget> items) => ListView(
  padding: const EdgeInsets.fromLTRB(18, 6, 18, 36),
  children: items,
);
Widget mark() => Container(
  width: 40,
  height: 40,
  decoration: BoxDecoration(
    color: mint.withValues(alpha: .11),
    borderRadius: BorderRadius.circular(13),
  ),
  child: const Icon(Icons.layers_outlined, color: mint, size: 26),
);
Widget field(
  TextEditingController c,
  String name, {
  bool password = false,
  int lines = 1,
  int? limit,
  TextInputType? type,
  String? hint,
}) => TextField(
  controller: c,
  obscureText: password,
  enableSuggestions: !password,
  autocorrect: false,
  maxLines: lines,
  maxLength: limit,
  keyboardType:
      type ?? (lines > 1 ? TextInputType.multiline : TextInputType.text),
  decoration: InputDecoration(
    labelText: name,
    hintText: hint,
    alignLabelWithHint: true,
    counterText: '',
  ),
);
Future<String?> modal(
  BuildContext context,
  String titleText,
  String help,
  List<String> choices,
) => showDialog<String>(
  context: context,
  builder: (c) => AlertDialog(
    title: Text(titleText),
    content: SingleChildScrollView(child: Text(help)),
    actions: [
      TextButton(
        onPressed: () => Navigator.pop(c),
        child: const Text('Cancel'),
      ),
      for (final v in choices)
        FilledButton(onPressed: () => Navigator.pop(c, v), child: Text(v)),
    ],
  ),
);
void showGuide(BuildContext c, Store s) {
  Navigator.push(
    c,
    MaterialPageRoute(
      builder: (ctx) => Scaffold(
        appBar: AppBar(
          title: const Text('Muse instructions'),
          actions: [
            IconButton(
              tooltip: 'Copy instructions',
              icon: const Icon(Icons.copy_all_outlined),
              onPressed: () async {
                await Clipboard.setData(ClipboardData(text: s.guide));
                if (ctx.mounted)
                  ScaffoldMessenger.of(ctx).showSnackBar(
                    const SnackBar(content: Text('Instructions copied.')),
                  );
              },
            ),
          ],
        ),
        body: SingleChildScrollView(
          padding: const EdgeInsets.all(20),
          child: SelectableText(s.guide, style: const TextStyle(height: 1.5)),
        ),
      ),
    ),
  );
}

Widget badge(Investigation i) => actions([
  pill(i.status),
  note('${i.facts.length} facts   ·   ${i.seenUrls.length} sources'),
]);
