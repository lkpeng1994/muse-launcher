package com.seekstars.muselauncher;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** Display-only project names from each profile's own Muse web page. */
final class MuseSpaceProjects {
    private final SharedPreferences prefs;

    MuseSpaceProjects(SharedPreferences prefs) {
        this.prefs = prefs;
    }

    private Set<String> titles(Account account) {
        if (!account.logged) return Collections.emptySet();
        String saved = prefs.getString("titles." + account.id, null);
        if (saved == null) {
            // Older builds saved only the display string. Replace it on the next successful read.
            String legacy = prefs.getString(Long.toString(account.id), "");
            return legacy.isEmpty() ? Collections.emptySet() : new LinkedHashSet<>(Arrays.asList(legacy.split("、")));
        }
        try {
            return parseTitles(new JSONArray(saved));
        } catch (JSONException ignored) {
            return Collections.emptySet();
        }
    }

    String names(Account account) {
        return String.join("、", titles(account));
    }

    boolean matches(Account account, String lowerCaseQuery) {
        for (String title : titles(account)) {
            if (title.toLowerCase(Locale.ROOT).contains(lowerCaseQuery)) return true;
        }
        return false;
    }

    void forget(long id) {
        String legacy = Long.toString(id);
        String key = "titles." + id;
        if (prefs.contains(key) || prefs.contains(legacy)) prefs.edit().remove(key).remove(legacy).apply();
    }

    private static Set<String> parseTitles(JSONArray values) throws JSONException {
        Set<String> titles = new LinkedHashSet<>();
        for (int i = 0; i < values.length() && titles.size() < 100; i++) {
            Object value = values.get(i);
            if (value instanceof String && !((String) value).trim().isEmpty()) {
                titles.add(((String) value).trim());
            }
        }
        return titles;
    }

    boolean update(Account account, String result) {
        if (!account.logged || result == null || !result.startsWith("{") || result.length() > 65536) return false;
        try {
            JSONObject snapshot = new JSONObject(result);
            boolean library = snapshot.getBoolean("library");
            JSONArray values = snapshot.getJSONArray("titles");
            Set<String> names = parseTitles(values);
            if (names.isEmpty() && (!library || values.length() > 0)) return false;
            // The navigation may list only recent spaces. Only the library can remove titles.
            if (!library) {
                for (String previous : titles(account)) {
                    if (names.size() >= 100) break;
                    names.add(previous);
                }
            }
            String key = "titles." + account.id;
            String encoded = new JSONArray(names).toString();
            if (encoded.equals(prefs.getString(key, null))) return false;
            prefs.edit().remove(Long.toString(account.id)).putString(key, encoded).apply();
            return true;
        } catch (JSONException ignored) {
            return false;
        }
    }

    // The card button is an empty overlay. Its accessible name combines separate
    // title and activity nodes. Only read the title, never chat or status text.
    static final String READ = """
            (() => {
              if (location.origin !== 'https://muse.ai') return null;
              const titles = new Set();
              const add = s => {
                const name = (s || '').replace(/\\s+/g,' ').trim();
                if (name && titles.size < 100) titles.add(name.slice(0,160));
              };
              const library = location.pathname.startsWith('/library/artifacts');
              if (library) {
                const query = new URLSearchParams(location.search);
                if (query.has('q') || query.has('search') ||
                    (query.has('view') && query.get('view') !== 'web')) return null;
                for (const card of document.querySelectorAll('[data-pel-click="library_space_row_click"]')) {
                  const ids = (card.getAttribute('aria-labelledby') || '').split(/\\s+/);
                  const title = ids.find(id => id.endsWith('-title'));
                  if (title) add(document.getElementById(title)?.textContent);
                }
                if (titles.size) return {library,titles:[...titles]};
                if (/^(暂无空间|还没有空间|没有空间|No spaces yet|No spaces)$/im.test(document.body.innerText))
                  return {library,titles:[]};
                return null;
              }
              for (const item of document.querySelectorAll('[data-pel-click="space_tab_click"][aria-label]'))
                add(item.getAttribute('aria-label'));
              return titles.size ? {library,titles:[...titles]} : null;
            })()
            """;
}
