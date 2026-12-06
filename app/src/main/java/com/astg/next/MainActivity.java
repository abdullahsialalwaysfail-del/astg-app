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
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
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
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Home, search, library, downloads and settings, with a bottom bar. */
public class MainActivity extends AppCompatActivity {
    private static final int TAB_HOME = 0;
    private static final int TAB_SEARCH = 1;
    private static final int TAB_LIBRARY = 2;
    private static final int TAB_DOWNLOADS = 3;
    private static final int TAB_SETTINGS = 4;
    private static final int REQ_NOTIFICATIONS = 11;
    private static final long FRESH_MS = 5 * 60 * 1000L;
    private static final String FOR_YOU = "foryou";
    private static final String RELEASES_URL =
            "https://github.com/abdullahsialalwaysfail-del/astg-app/releases";

    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final Handler ui = new Handler(Looper.getMainLooper());

    private VideoAdapter adapter;
    private DownloadAdapter downloadAdapter;
    private RecyclerView list;
    private RecyclerView downloadsList;
    private SwipeRefreshLayout swipe;
    private View settingsPanel;
    private ProgressBar progress;
    private TextView message;
    private EditText searchInput;
    private MaterialButtonToggleGroup libraryToggle;
    private View chipsScroll;
    private ChipGroup chipGroup;
    private BottomNavigationView nav;

    private final Map<String, List<VideoEntry>> kioskCache = new HashMap<>();
    private final Map<String, Engine.Pager> kioskPagers = new HashMap<>();
    private List<String> kioskIds;
    private String currentKiosk;
    private boolean buildingChips;

    private List<VideoEntry> searchItems;
    private Engine.Pager searchPager;
    private String lastQuery;
    private int tab = TAB_HOME;
    private int loadToken;
    private boolean loadingMore;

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
        settingsPanel = findViewById(R.id.settingsPanel);
        progress = findViewById(R.id.progress);
        message = findViewById(R.id.message);
        searchInput = findViewById(R.id.searchInput);
        libraryToggle = findViewById(R.id.libraryToggle);
        chipsScroll = findViewById(R.id.chipsScroll);
        chipGroup = findViewById(R.id.homeChips);
        nav = findViewById(R.id.bottomNav);

        adapter = new VideoAdapter(this::openVideo);
        final LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        list.setLayoutManager(layoutManager);
        list.setAdapter(adapter);
        list.setItemViewCacheSize(8);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@androidx.annotation.NonNull final RecyclerView rv,
                                   final int dx, final int dy) {
                if (dy > 0 && layoutManager.findLastVisibleItemPosition()
                        >= adapter.getItemCount() - 4) {
                    loadMore();
                }
            }
        });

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
                    hideKeyboard();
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
            } else if (id == R.id.nav_downloads) {
                tab = TAB_DOWNLOADS;
            } else {
                tab = TAB_SETTINGS;
            }
            updateTabUi();
            return true;
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (tab != TAB_HOME) {
                    nav.setSelectedItemId(R.id.nav_home);
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });

        setupSettings();
        askNotificationPermission();
        updateTabUi();
        if (savedInstanceState == null) {
            handleIncoming(getIntent());
        }
    }

    @Override
    protected void onNewIntent(@androidx.annotation.NonNull final Intent intent) {
        super.onNewIntent(intent);
        handleIncoming(intent);
    }

    /** A YouTube link opened with (or shared to) ASTG. */
    private void handleIncoming(final Intent intent) {
        final String url = UrlUtil.extract(intent);
        if (url != null) {
            final Intent player = new Intent(this, PlayerActivity.class);
            player.putExtra(PlayerActivity.EXTRA_URL, url);
            startActivity(player);
        }
    }

    private void hideKeyboard() {
        final InputMethodManager imm =
                (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
        }
        searchInput.clearFocus();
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
        final boolean lists = tab == TAB_HOME || tab == TAB_SEARCH || tab == TAB_LIBRARY;
        searchInput.setVisibility(tab == TAB_HOME || tab == TAB_SEARCH
                ? View.VISIBLE : View.GONE);
        chipsScroll.setVisibility(tab == TAB_HOME ? View.VISIBLE : View.GONE);
        libraryToggle.setVisibility(tab == TAB_LIBRARY ? View.VISIBLE : View.GONE);
        swipe.setVisibility(lists ? View.VISIBLE : View.GONE);
        downloadsList.setVisibility(tab == TAB_DOWNLOADS ? View.VISIBLE : View.GONE);
        settingsPanel.setVisibility(tab == TAB_SETTINGS ? View.VISIBLE : View.GONE);
        message.setOnClickListener(null);
        message.setClickable(false);
        if (tab == TAB_HOME) {
            showHome();
        } else if (tab == TAB_SEARCH) {
            showSearch();
        } else if (tab == TAB_LIBRARY) {
            showLibrary();
        } else if (tab == TAB_DOWNLOADS) {
            showDownloads();
        } else {
            setLoading(false);
            message.setVisibility(View.GONE);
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

        final Chip shortsChip = (Chip) getLayoutInflater()
                .inflate(R.layout.item_chip, chipGroup, false);
        shortsChip.setCheckable(false);
        shortsChip.setText(R.string.shorts);
        shortsChip.setOnClickListener(v -> startActivity(new Intent(this, ShortsActivity.class)));
        chipGroup.addView(shortsChip);

        final Chip forYouChip = (Chip) getLayoutInflater()
                .inflate(R.layout.item_chip, chipGroup, false);
        forYouChip.setId(View.generateViewId());
        forYouChip.setTag(FOR_YOU);
        forYouChip.setText(R.string.for_you);
        chipGroup.addView(forYouChip);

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
                final Engine.Paged result = FOR_YOU.equals(id)
                        ? new Engine.Paged(Recommendations.load(MainActivity.this), null)
                        : Engine.kioskPaged(id);
                ListCache.put(MainActivity.this, key, result.items);
                if (kioskIds != null && id.equals(kioskIds.get(0))) {
                    ListCache.put(MainActivity.this, "kiosk_default", result.items);
                }
                ui.post(() -> {
                    kioskCache.put(id, result.items);
                    kioskPagers.put(id, result.pager);
                    if (tab == TAB_HOME && id.equals(currentKiosk) && token == loadToken) {
                        show(result.items, R.string.nothing_found, !haveOnScreen, true);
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
        updateTabUi();
        final int token = ++loadToken;
        setLoading(true);
        io.execute(() -> {
            try {
                final Engine.Paged result = Engine.searchPaged(query);
                ui.post(() -> {
                    searchItems = result.items;
                    searchPager = result.pager;
                    if (tab == TAB_SEARCH && token == loadToken) {
                        show(result.items, R.string.nothing_found, true, true);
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

    // ---------- scrolling: load more ----------

    private void loadMore() {
        if (loadingMore) {
            return;
        }
        final Engine.Pager pager;
        final List<VideoEntry> base;
        final String kiosk = currentKiosk;
        final int currentTab = tab;
        if (currentTab == TAB_HOME) {
            pager = kioskPagers.get(kiosk);
            base = kioskCache.get(kiosk);
        } else if (currentTab == TAB_SEARCH) {
            pager = searchPager;
            base = searchItems;
        } else {
            return;
        }
        if (pager == null || base == null || !pager.hasMore()) {
            return;
        }
        loadingMore = true;
        io.execute(() -> {
            try {
                final List<VideoEntry> more = pager.loadMore();
                ui.post(() -> {
                    loadingMore = false;
                    final Set<String> seen = new HashSet<>();
                    final List<VideoEntry> all = new ArrayList<>();
                    for (final VideoEntry e : base) {
                        if (seen.add(e.url)) {
                            all.add(e);
                        }
                    }
                    for (final VideoEntry e : more) {
                        if (seen.add(e.url)) {
                            all.add(e);
                        }
                    }
                    if (currentTab == TAB_HOME) {
                        kioskCache.put(kiosk, all);
                    } else {
                        searchItems = all;
                    }
                    if (tab == currentTab && (currentTab != TAB_HOME
                            || kiosk.equals(currentKiosk))) {
                        adapter.setItems(all);
                    }
                });
            } catch (final Exception e) {
                ui.post(() -> loadingMore = false);
            }
        });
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

    // ---------- settings ----------

    private void setupSettings() {
        final MaterialSwitch autoplay = findViewById(R.id.swAutoplay);
        final MaterialSwitch dataSaver = findViewById(R.id.swDataSaver);
        final MaterialSwitch pipSwitch = findViewById(R.id.swPip);
        final TextView quality = findViewById(R.id.tvQuality);

        final MaterialSwitch dynamic = findViewById(R.id.swDynamic);
        dynamic.setChecked(AstgSettings.dynamicColors(this));
        dynamic.setOnCheckedChangeListener((b, on) -> {
            AstgSettings.setDynamicColors(this, on);
            Toast.makeText(this, R.string.restart_needed, Toast.LENGTH_LONG).show();
        });
        autoplay.setChecked(AstgSettings.autoplay(this));
        dataSaver.setChecked(AstgSettings.dataSaver(this));
        pipSwitch.setChecked(AstgSettings.autoPip(this));
        autoplay.setOnCheckedChangeListener((b, on) -> AstgSettings.setAutoplay(this, on));
        dataSaver.setOnCheckedChangeListener((b, on) -> AstgSettings.setDataSaver(this, on));
        pipSwitch.setOnCheckedChangeListener((b, on) -> AstgSettings.setAutoPip(this, on));

        quality.setText(qualityLabel(AstgSettings.defaultQuality(this)));
        findViewById(R.id.rowQuality).setOnClickListener(v -> {
            final String[] labels = {getString(R.string.auto_quality), "360p", "480p",
                    "720p", "1080p"};
            final int[] heights = {-1, 360, 480, 720, 1080};
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.default_quality)
                    .setItems(labels, (d, which) -> {
                        AstgSettings.setDefaultQuality(this, heights[which]);
                        quality.setText(qualityLabel(heights[which]));
                    })
                    .show();
        });

        findViewById(R.id.rowClearHistory).setOnClickListener(v -> {
            Library.clearHistory(this);
            Toast.makeText(this, R.string.history_cleared, Toast.LENGTH_SHORT).show();
        });

        String version = "";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (final PackageManager.NameNotFoundException e) {
            // ignore
        }
        ((TextView) findViewById(R.id.tvVersion)).setText(
                getString(R.string.version_format, version));
        findViewById(R.id.rowUpdates).setOnClickListener(v -> openLink(RELEASES_URL));
        findViewById(R.id.rowLicense).setOnClickListener(
                v -> openLink("https://www.gnu.org/licenses/gpl-3.0.html"));
    }

    private String qualityLabel(final int height) {
        return height <= 0 ? getString(R.string.auto_quality) : height + "p";
    }

    private void openLink(final String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (final ActivityNotFoundException e) {
            Toast.makeText(this, url, Toast.LENGTH_LONG).show();
        }
    }

    // ---------- shared ----------

    private void show(final List<VideoEntry> items, final int emptyText,
                      final boolean scrollTop, final boolean prefetch) {
        setLoading(false);
        message.setOnClickListener(null);
        message.setClickable(false);
        adapter.setItems(items);
        if (scrollTop) {
            list.scrollToPosition(0);
            if (!items.isEmpty()) {
                list.setLayoutAnimation(android.view.animation.AnimationUtils
                        .loadLayoutAnimation(this, R.anim.layout_slide_up));
                list.scheduleLayoutAnimation();
            }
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
        message.setOnClickListener(v -> refresh());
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
