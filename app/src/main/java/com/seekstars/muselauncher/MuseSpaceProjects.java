package com.seekstars.muselauncher;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.LinkedHashSet;
import java.util.Set;

/** Display-only project names from each profile's own Muse web page. */
final class MuseSpaceProjects {
    private final SharedPreferences prefs;

    MuseSpaceProjects(SharedPreferences prefs) {
        this.prefs = prefs;
    }

    String names(Account account) {
        return account.logged ? prefs.getString(Long.toString(account.id), "") : "";
    }

    void forget(long id) {
        String key = Long.toString(id);
        if (prefs.contains(key)) prefs.edit().remove(key).apply();
    }

    boolean update(Account account, String result) {
        if (!account.logged || result == null || !result.startsWith("[") || result.length() > 65536) return false;
        Set<String> titles = new LinkedHashSet<>();
        try {
            JSONArray values = new JSONArray(result);
            for (int i = 0; i < values.length(); i++) {
                String title = values.getString(i).trim();
                if (!title.isEmpty()) titles.add(title);
            }
            // Only an explicit empty state may clear the previous snapshot.
            if (values.length() > 0 && titles.isEmpty()) return false;
        } catch (JSONException ignored) {
            return false;
        }
        String joined = String.join("、", titles);
        if (joined.equals(names(account))) return false;
        prefs.edit().putString(Long.toString(account.id), joined).apply();
        return true;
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
                if (titles.size) return [...titles];
                if (/^(暂无空间|还没有空间|没有空间|No spaces yet|No spaces)$/im.test(document.body.innerText))
                  return [];
                return null;
              }
              for (const item of document.querySelectorAll('[data-pel-click="space_tab_click"][aria-label]'))
                add(item.getAttribute('aria-label'));
              return titles.size ? [...titles] : null;
            })()
            """;
}
