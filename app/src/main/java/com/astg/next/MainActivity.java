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

import org.schabi.newpipe.extractor.stream.StreamInfoItem;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Home (trending) and search, in one screen with a bottom bar. */
public class MainActivity extends AppCompatActivity {
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private VideoAdapter adapter;
    private RecyclerView list;
    private ProgressBar progress;
    private TextView message;
    private EditText searchInput;

    private List<StreamInfoItem> homeItems;
    private List<StreamInfoItem> searchItems;
    private boolean showingSearch;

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
        final BottomNavigationView nav = findViewById(R.id.bottomNav);

        adapter = new VideoAdapter(this::openVideo);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);

        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                final String query = searchInput.getText().toString().trim();
                if (!query.isEmpty()) {
                    doSearch(query);
                    nav.getMenu().findItem(R.id.nav_search).setChecked(true);
                }
                return true;
            }
            return false;
        });

        nav.setOnItemSelectedListener(item -> {
            if (item.getItemId() == R.id.nav_home) {
                showingSearch = false;
                showHome();
            } else {
                showingSearch = true;
                showSearch();
            }
            return true;
        });

        showHome();
    }

    private void showHome() {
        if (homeItems != null) {
            show(homeItems);
            return;
        }
        setLoading(true);
        io.execute(() -> {
            try {
                final List<StreamInfoItem> result = Engine.trending();
                ui.post(() -> {
                    homeItems = result;
                    if (!showingSearch) {
                        show(result);
                    }
                });
            } catch (final Exception e) {
                ui.post(() -> showError(e));
            }
        });
    }

    private void showSearch() {
        if (searchItems != null) {
            show(searchItems);
        } else {
            adapter.setItems(java.util.Collections.emptyList());
            setLoading(false);
            message.setText(R.string.search_hint_message);
            message.setVisibility(View.VISIBLE);
            searchInput.requestFocus();
        }
    }

    private void doSearch(final String query) {
        showingSearch = true;
        setLoading(true);
        io.execute(() -> {
            try {
                final List<StreamInfoItem> result = Engine.search(query);
                ui.post(() -> {
                    searchItems = result;
                    if (showingSearch) {
                        show(result);
                    }
                });
            } catch (final Exception e) {
                ui.post(() -> showError(e));
            }
        });
    }

    private void show(final List<StreamInfoItem> items) {
        setLoading(false);
        adapter.setItems(items);
        list.scrollToPosition(0);
        if (items.isEmpty()) {
            message.setText(R.string.nothing_found);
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

    private void openVideo(final StreamInfoItem item) {
        final Intent intent = new Intent(this, PlayerActivity.class);
        intent.putExtra(PlayerActivity.EXTRA_URL, item.getUrl());
        intent.putExtra(PlayerActivity.EXTRA_TITLE, item.getName());
        startActivity(intent);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }
}
