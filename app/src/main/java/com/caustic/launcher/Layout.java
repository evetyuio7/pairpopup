package com.caustic.launcher;

import android.content.SharedPreferences;
import java.util.*;
import org.json.*;
import static com.caustic.launcher.Home.*;

/** Mutable only on the UI thread after publication. Save an independent snapshot on the I/O queue. */
final class Layout {
    final ArrayList<ArrayList<String>> pages = new ArrayList<>();
    final ArrayList<String> dock = new ArrayList<>();
    final LinkedHashMap<String,Folder> folders = new LinkedHashMap<>();
    final HashSet<String> known = new HashSet<>();
    final ArrayList<Widget> widgets = new ArrayList<>();
    boolean initialized;

    static Layout read(SharedPreferences p) throws JSONException {
        Layout layout = new Layout();
        layout.initialized = p.getBoolean("initialized",false);
        JSONArray rows = new JSONArray(p.getString("pages","[]"));
        for(int i=0;i<rows.length();i++) {
            ArrayList<String> row = new ArrayList<>();
            strings(rows.getJSONArray(i),row);
            layout.pages.add(row);
        }
        if(layout.pages.isEmpty()) layout.pages.add(new ArrayList<>());
        strings(new JSONArray(p.getString("dock","[]")),layout.dock);
        layout.known.addAll(p.getStringSet("known",Collections.emptySet()));
        JSONArray fs = new JSONArray(p.getString("folders","[]"));
        for(int i=0;i<fs.length();i++) {
            JSONObject obj = fs.getJSONObject(i);
            Folder f = new Folder(obj.getString("id"),obj.getString("name"));
            strings(obj.getJSONArray("items"),f.items);
            layout.folders.put(f.id,f);
        }
        JSONArray ws = new JSONArray(p.getString("widgets","[]"));
        for(int i=0;i<ws.length();i++) {
            JSONObject w = ws.getJSONObject(i);
            layout.widgets.add(new Widget(w.getInt("id"),w.getInt("page"),w.getInt("height")));
        }
        return layout;
    }

    private static void strings(JSONArray array,List<String> list) throws JSONException {
        for(int j=0;j<array.length();j++) list.add(array.isNull(j)?"":array.getString(j));
    }

    Layout copy() {
        Layout snapshot = new Layout();
        for(ArrayList<String> row:pages) snapshot.pages.add(new ArrayList<>(row));
        snapshot.dock.addAll(dock);
        snapshot.known.addAll(known);
        for(Folder f:folders.values()) {
            Folder next = new Folder(f.id,f.name);
            next.items.addAll(f.items);
            snapshot.folders.put(f.id,next);
        }
        for(Widget w:widgets) snapshot.widgets.add(new Widget(w.id,w.page,w.height));
        return snapshot;
    }

    void write(SharedPreferences p) throws JSONException {
        JSONArray rows=new JSONArray(), fs=new JSONArray(), ws=new JSONArray();
        for(ArrayList<String> row:pages) rows.put(new JSONArray(row));
        for(Folder f:folders.values()) fs.put(new JSONObject().put("id",f.id)
                .put("name",f.name).put("items",new JSONArray(f.items)));
        for(Widget w:widgets) ws.put(new JSONObject().put("id",w.id)
                .put("page",w.page).put("height",w.height));
        p.edit().putBoolean("initialized",true).putString("pages",rows.toString())
                .putString("dock",new JSONArray(dock).toString()).putString("folders",fs.toString())
                .putString("widgets",ws.toString()).putStringSet("known",known).apply();
    }
}
