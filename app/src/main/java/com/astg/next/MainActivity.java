package com.astg.next;

import android.content.Intent;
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

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButtonToggleGroup;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Home (trending), search and library, with a bottom bar. */
public class MainActivity extends AppCompatActivity {
    private static final int TAB_HOME = 0;
    private static final int TAB_SEARCH = 1;
    private static final int TAB_LIBRARY = 2;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private VideoAdapter adapter;
    private RecyclerView list;
    private ProgressBar progress;
    private TextView message;
    private EditText searchInput;
    private MaterialButtonToggleGroup libraryToggle;

    private List<VideoEntry> homeItems;
    private List<VideoEntry> searchItems;
    private int tab = TAB_HOME;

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
        progress = findViewById(R.id.progress);
        message = findViewById(R.id.message);
        searchInput = findViewById(R.id.searchInput);
        libraryToggle = findViewById(R.id.libraryToggle);
        final BottomNavigationView nav = findViewById(R.id.bottomNav);

        adapter = new VideoAdapter(this::openVideo);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);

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

        updateTabUi();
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
        libraryToggle.setVisibility(tab == TAB_LIBRARY ? View.VISIBLE : View.GONE);
        if (tab == TAB_HOME) {
            showHome();
        } else if (tab == TAB_SEARCH) {
            showSearch();
        } else {
            showLibrary();
        }
    }

    private void showHome() {
        if (homeItems != null) {
            show(homeItems, R.string.nothing_found);
            return;
        }
        setLoading(true);
        io.execute(() -> {
            try {
                final List<VideoEntry> result = Engine.trending();
                ui.post(() -> {
                    homeItems = result;
                    if (tab == TAB_HOME) {
                        show(result, R.string.nothing_found);
                    }
                });
            } catch (final Exception e) {
                ui.post(() -> showError(e));
            }
        });
    }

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

    private void showLibrary() {
        final boolean saved = libraryToggle.getCheckedButtonId() == R.id.btnSaved;
        show(saved ? Library.saved(this) : Library.history(this),
                saved ? R.string.library_saved_empty : R.string.library_history_empty);
    }

    private void doSearch(final String query) {
        tab = TAB_SEARCH;
        updateTabUiVisibilityOnly();
        setLoading(true);
        io.execute(() -> {
            try {
                final List<VideoEntry> result = Engine.search(query);
                ui.post(() -> {
                    searchItems = result;
                    if (tab == TAB_SEARCH) {
                        show(result, R.string.nothing_found);
                    }
                });
            } catch (final Exception e) {
                ui.post(() -> showError(e));
            }
        });
    }

    private void updateTabUiVisibilityOnly() {
        searchInput.setVisibility(View.VISIBLE);
        libraryToggle.setVisibility(View.GONE);
    }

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
