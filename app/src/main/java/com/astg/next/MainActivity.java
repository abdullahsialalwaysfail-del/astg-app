package com.astg.next;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;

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

/** Home (categories), search and library (saved, history, subscriptions). */
public class MainActivity extends AppCompatActivity {
    private static final int TAB_HOME = 0;
    private static final int TAB_SEARCH = 1;
    private static final int TAB_LIBRARY = 2;
    private static final int REQ_NOTIFICATIONS = 11;

    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final Handler ui = new Handler(Looper.getMainLooper());

    private VideoAdapter adapter;
    private RecyclerView list;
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
            } else {
                tab = TAB_LIBRARY;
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
    protected void onResume() {
        super.onResume();
        if (tab == TAB_LIBRARY) {
            showLibrary();
        }
    }

    private void updateTabUi() {
        searchInput.setVisibility(tab == TAB_LIBRARY ? View.GONE : View.VISIBLE);
        chipsScroll.setVisibility(tab == TAB_HOME ? View.VISIBLE : View.GONE);
        libraryToggle.setVisibility(tab == TAB_LIBRARY ? View.VISIBLE : View.GONE);
        if (tab == TAB_HOME) {
            showHome();
        } else if (tab == TAB_SEARCH) {
            showSearch();
        } else {
            showLibrary();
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
        } else {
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
        setLoading(true);
        io.execute(() -> {
            try {
                final List<String> ids = Engine.kioskIds();
                ui.post(() -> {
                    kioskIds = ids;
                    currentKiosk = ids.get(0);
                    buildChips();
                    if (token == loadToken) {
                        loadKiosk(false);
                    }
                });
            } catch (final Exception e) {
                ui.post(() -> showError(e));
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

    private void loadKiosk(final boolean force) {
        final String id = currentKiosk;
        if (id == null) {
            return;
        }
        if (!force && kioskCache.containsKey(id)) {
            show(kioskCache.get(id), R.string.nothing_found);
            return;
        }
        final int token = ++loadToken;
        setLoading(true);
        io.execute(() -> {
            try {
                final List<VideoEntry> result = Engine.kiosk(id);
                ui.post(() -> {
                    kioskCache.put(id, result);
                    if (tab == TAB_HOME && token == loadToken) {
                        show(result, R.string.nothing_found);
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

    // ---------- search ----------

    private void showSearch() {
        if (searchItems != null) {
            show(searchItems, R.string.nothing_found);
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
        searchInput.setVisibility(View.VISIBLE);
        chipsScroll.setVisibility(View.GONE);
        libraryToggle.setVisibility(View.GONE);
        final int token = ++loadToken;
        setLoading(true);
        io.execute(() -> {
            try {
                final List<VideoEntry> result = Engine.search(query);
                ui.post(() -> {
                    searchItems = result;
                    if (tab == TAB_SEARCH && token == loadToken) {
                        show(result, R.string.nothing_found);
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

    // ---------- library ----------

    private void showLibrary() {
        final int checked = libraryToggle.getCheckedButtonId();
        if (checked == R.id.btnSubs) {
            showSubsFeed();
        } else if (checked == R.id.btnHistory) {
            show(Library.history(this), R.string.library_history_empty);
        } else {
            show(Library.saved(this), R.string.library_saved_empty);
        }
    }

    private void showSubsFeed() {
        final List<ChannelEntry> subs = Library.subs(this);
        if (subs.isEmpty()) {
            show(Collections.emptyList(), R.string.subs_empty);
            return;
        }
        final int token = ++loadToken;
        setLoading(true);
        io.execute(() -> {
            final List<VideoEntry> feed = Engine.feed(subs);
            ui.post(() -> {
                if (tab == TAB_LIBRARY && token == loadToken
                        && libraryToggle.getCheckedButtonId() == R.id.btnSubs) {
                    show(feed, R.string.nothing_found);
                }
            });
        });
    }

    // ---------- shared ----------

    private void show(final List<VideoEntry> items, final int emptyText) {
        setLoading(false);
        adapter.setItems(items);
        list.scrollToPosition(0);
        if (items.isEmpty()) {
            message.setText(emptyText);
            message.setVisibility(View.VISIBLE);
        } else {
            message.setVisibility(View.GONE);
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
