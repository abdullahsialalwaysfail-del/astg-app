package com.astg.next;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Home (categories), search, library and downloads, with a bottom bar. */
public class MainActivity extends AppCompatActivity {
    private static final int TAB_HOME = 0;
    private static final int TAB_SEARCH = 1;
    private static final int TAB_LIBRARY = 2;
    private static final int TAB_DOWNLOADS = 3;
    private static final int REQ_NOTIFICATIONS = 11;
    private static final long FRESH_MS = 5 * 60 * 1000L;

    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final Handler ui = new Handler(Looper.getMainLooper());

    private VideoAdapter adapter;
    private DownloadAdapter downloadAdapter;
    private RecyclerView list;
    private RecyclerView downloadsList;
    private SwipeRefreshLayout swipe;
    private ProgressBar progress;
    private TextView message;
    private EditText searchInput;
    private MaterialButtonToggleGroup libraryToggle;
    private View chipsScroll;
    private ChipGroup chipGroup;

    private final Map<String, List<VideoEntry>> kioskCache = new HashMap<>();
    private List<String> kioskIds;
    private String currentKiosk;
    private boolean buildingChips;

    private List<VideoEntry> searchItems;
    private String lastQuery;
    private int tab = TAB_HOME;
    private int loadToken;

    private final Downloads.Listener downloadsListener = () -> {
        if (tab == TAB_DOWNLOADS) {
            showDownloads();
        }
    };

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        final View root = findViewById(R.id.root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            final Insets bars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(0, bars.top, 0, bars.bottom);
            return windowInsets;
        });

        list = findViewById(R.id.list);
        downloadsList = findViewById(R.id.downloadsList);
        swipe = findViewById(R.id.swipe);
        progress = findViewById(R.id.progress);
        message = findViewById(R.id.message);
        searchInput = findViewById(R.id.searchInput);
        libraryToggle = findViewById(R.id.libraryToggle);
        chipsScroll = findViewById(R.id.chipsScroll);
        chipGroup = findViewById(R.id.homeChips);
        final BottomNavigationView nav = findViewById(R.id.bottomNav);

        adapter = new VideoAdapter(this::openVideo);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);
        list.setItemViewCacheSize(8);

        downloadAdapter = new DownloadAdapter(new DownloadAdapter.Actions() {
            @Override
            public void onToggle(final DownloadItem item) {
                final Downloads d = Downloads.get(MainActivity.this);
                if (item.state == DownloadItem.DOWNLOADING
                        || item.state == DownloadItem.QUEUED) {
                    d.pause(item.id);
                } else {
                    d.resume(item.id);
                }
            }

            @Override
            public void onRemove(final DownloadItem item) {
                Downloads.get(MainActivity.this).remove(item.id);
            }

            @Override
            public void onOpen(final DownloadItem item) {
                openDownloaded(item);
            }
        });
        downloadsList.setLayoutManager(new LinearLayoutManager(this));
        downloadsList.setAdapter(downloadAdapter);
        downloadsList.setItemAnimator(null);

        swipe.setColorSchemeResources(R.color.astg_blue);
        swipe.setProgressBackgroundColorSchemeResource(R.color.astg_pill);
        swipe.setOnRefreshListener(this::refresh);

        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                final String query = searchInput.getText().toString().trim();
                if (!query.isEmpty()) {
                    nav.getMenu().findItem(R.id.nav_search).setChecked(true);
                    doSearch(query);
                }
                return true;
            }
            return false;
        });

        libraryToggle.check(R.id.btnSaved);
        libraryToggle.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked && tab == TAB_LIBRARY) {
                showLibrary();
            }
        });

        chipGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (buildingChips || checkedIds.isEmpty()) {
                return;
            }
            final View chip = group.findViewById(checkedIds.get(0));
            currentKiosk = (String) chip.getTag();
            if (tab == TAB_HOME) {
                loadKiosk(false);
            }
        });

        nav.setOnItemSelectedListener(item -> {
            final int id = item.getItemId();
            if (id == R.id.nav_home) {
                tab = TAB_HOME;
            } else if (id == R.id.nav_search) {
                tab = TAB_SEARCH;
            } else if (id == R.id.nav_library) {
                tab = TAB_LIBRARY;
            } else {
                tab = TAB_DOWNLOADS;
            }
            updateTabUi();
            return true;
        });

        askNotificationPermission();
        updateTabUi();
    }

    private void askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQ_NOTIFICATIONS);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        Downloads.get(this).addListener(downloadsListener);
    }

    @Override
    protected void onStop() {
        super.onStop();
        Downloads.get(this).removeListener(downloadsListener);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (tab == TAB_LIBRARY) {
            showLibrary();
        } else if (tab == TAB_DOWNLOADS) {
            showDownloads();
        }
    }

    private void updateTabUi() {
        final boolean downloadsTab = tab == TAB_DOWNLOADS;
        searchInput.setVisibility(tab == TAB_HOME || tab == TAB_SEARCH
                ? View.VISIBLE : View.GONE);
        chipsScroll.setVisibility(tab == TAB_HOME ? View.VISIBLE : View.GONE);
        libraryToggle.setVisibility(tab == TAB_LIBRARY ? View.VISIBLE : View.GONE);
        swipe.setVisibility(downloadsTab ? View.GONE : View.VISIBLE);
        downloadsList.setVisibility(downloadsTab ? View.VISIBLE : View.GONE);
        if (tab == TAB_HOME) {
            showHome();
        } else if (tab == TAB_SEARCH) {
            showSearch();
        } else if (tab == TAB_LIBRARY) {
            showLibrary();
        } else {
            showDownloads();
        }
    }

    private void refresh() {
        swipe.setRefreshing(false);
        if (tab == TAB_HOME) {
            loadKiosk(true);
        } else if (tab == TAB_SEARCH) {
            if (lastQuery != null) {
                doSearch(lastQuery);
            }
        } else if (tab == TAB_LIBRARY) {
            showLibrary();
        }
    }

    // ---------- home ----------

    private void showHome() {
        if (kioskIds == null) {
            loadKioskIds();
        } else {
            loadKiosk(false);
        }
    }

    private void loadKioskIds() {
        final int token = ++loadToken;
        final ListCache.Cached cached = ListCache.get(this, "kiosk_default");
        if (cached != null) {
            show(cached.list, R.string.nothing_found, true, false);
        } else {
            setLoading(true);
        }
        io.execute(() -> {
            try {
                final List<String> ids = Engine.kioskIds();
                ui.post(() -> {
                    kioskIds = ids;
                    currentKiosk = ids.get(0);
                    buildChips();
                    if (token == loadToken) {
                        loadKiosk(true);
                    }
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    if (cached == null) {
                        showError(e);
                    }
                });
            }
        });
    }

    private void buildChips() {
        buildingChips = true;
        chipGroup.removeAllViews();
        for (final String id : kioskIds) {
            final Chip chip = (Chip) getLayoutInflater()
                    .inflate(R.layout.item_chip, chipGroup, false);
            chip.setId(View.generateViewId());
            chip.setTag(id);
            chip.setText(Engine.kioskTitle(id));
            chipGroup.addView(chip);
            if (id.equals(currentKiosk)) {
                chip.setChecked(true);
            }
        }
        buildingChips = false;
    }

    /** Shows the saved list at once (if any), then refreshes it from the network. */
    private void loadKiosk(final boolean force) {
        final String id = currentKiosk;
        if (id == null) {
            return;
        }
        final String key = "kiosk_" + id;
        final List<VideoEntry> memory = kioskCache.get(id);
        if (!force && memory != null) {
            show(memory, R.string.nothing_found, true, true);
            return;
        }
        final ListCache.Cached disk = ListCache.get(this, key);
        final boolean fresh = disk != null && System.currentTimeMillis() - disk.time < FRESH_MS;
        if (!force && disk != null) {
            show(disk.list, R.string.nothing_found, true, false);
            if (fresh) {
                kioskCache.put(id, disk.list);
                return;
            }
        } else {
            setLoading(true);
        }
        final boolean haveOnScreen = !force && disk != null;
        final int token = ++loadToken;
        io.execute(() -> {
            try {
                final List<VideoEntry> result = Engine.kiosk(id);
                ListCache.put(MainActivity.this, key, result);
                if (id.equals(kioskIds.get(0))) {
                    ListCache.put(MainActivity.this, "kiosk_default", result);
                }
                ui.post(() -> {
                    kioskCache.put(id, result);
                    if (tab == TAB_HOME && id.equals(currentKiosk) && token == loadToken) {
                        show(result, R.string.nothing_found, !haveOnScreen, true);
                    }
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    if (token == loadToken && !haveOnScreen) {
                        showError(e);
                    } else {
                        setLoading(false);
                    }
                });
            }
        });
    }

    // ---------- search ----------

    private void showSearch() {
        if (searchItems != null) {
            show(searchItems, R.string.nothing_found, true, false);
        } else {
            adapter.setItems(Collections.emptyList());
            setLoading(false);
            message.setText(R.string.search_hint_message);
            message.setVisibility(View.VISIBLE);
            searchInput.requestFocus();
        }
    }

    private void doSearch(final String query) {
        tab = TAB_SEARCH;
        lastQuery = query;
        updateTabUiVisibilityOnly();
        final int token = ++loadToken;
        setLoading(true);
        io.execute(() -> {
            try {
                final List<VideoEntry> result = Engine.search(query);
                ui.post(() -> {
                    searchItems = result;
                    if (tab == TAB_SEARCH && token == loadToken) {
                        show(result, R.string.nothing_found, true, true);
                    }
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    if (token == loadToken) {
                        showError(e);
                    }
                });
            }
        });
    }

    private void updateTabUiVisibilityOnly() {
        searchInput.setVisibility(View.VISIBLE);
        chipsScroll.setVisibility(View.GONE);
        libraryToggle.setVisibility(View.GONE);
        swipe.setVisibility(View.VISIBLE);
        downloadsList.setVisibility(View.GONE);
    }

    // ---------- library ----------

    private void showLibrary() {
        final int checked = libraryToggle.getCheckedButtonId();
        if (checked == R.id.btnSubs) {
            showSubsFeed();
        } else if (checked == R.id.btnHistory) {
            show(Library.history(this), R.string.library_history_empty, true, false);
        } else {
            show(Library.saved(this), R.string.library_saved_empty, true, false);
        }
    }

    private void showSubsFeed() {
        final List<ChannelEntry> subs = Library.subs(this);
        if (subs.isEmpty()) {
            show(Collections.emptyList(), R.string.subs_empty, true, false);
            return;
        }
        final int token = ++loadToken;
        setLoading(true);
        io.execute(() -> {
            final List<VideoEntry> feed = Engine.feed(subs);
            ui.post(() -> {
                if (tab == TAB_LIBRARY && token == loadToken
                        && libraryToggle.getCheckedButtonId() == R.id.btnSubs) {
                    show(feed, R.string.nothing_found, true, false);
                }
            });
        });
    }

    // ---------- downloads ----------

    private void showDownloads() {
        setLoading(false);
        final List<DownloadItem> all = Downloads.get(this).snapshot();
        downloadAdapter.setItems(all);
        if (all.isEmpty()) {
            message.setText(R.string.downloads_empty);
            message.setVisibility(View.VISIBLE);
        } else {
            message.setVisibility(View.GONE);
        }
    }

    private void openDownloaded(final DownloadItem item) {
        if (item.savedUri != null && item.savedUri.startsWith("content:")) {
            final Intent view = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(Uri.parse(item.savedUri), item.mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                startActivity(view);
                return;
            } catch (final ActivityNotFoundException e) {
                // fall through to the message below
            }
        }
        Toast.makeText(this, R.string.saved_to_downloads, Toast.LENGTH_LONG).show();
    }

    // ---------- shared ----------

    private void show(final List<VideoEntry> items, final int emptyText,
                      final boolean scrollTop, final boolean prefetch) {
        setLoading(false);
        adapter.setItems(items);
        if (scrollTop) {
            list.scrollToPosition(0);
        }
        if (items.isEmpty()) {
            message.setText(emptyText);
            message.setVisibility(View.VISIBLE);
        } else {
            message.setVisibility(View.GONE);
            if (prefetch && (tab == TAB_HOME || tab == TAB_SEARCH)) {
                Engine.prefetch(items, 2);
            }
        }
    }

    private void showError(final Exception e) {
        setLoading(false);
        message.setText(getString(R.string.error_prefix, String.valueOf(e.getMessage())));
        message.setVisibility(View.VISIBLE);
    }

    private void setLoading(final boolean loading) {
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        if (loading) {
            message.setVisibility(View.GONE);
        }
    }

    private void openVideo(final VideoEntry item) {
        final Intent intent = new Intent(this, PlayerActivity.class);
        intent.putExtra(PlayerActivity.EXTRA_URL, item.url);
        intent.putExtra(PlayerActivity.EXTRA_TITLE, item.title);
        startActivity(intent);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }
}
