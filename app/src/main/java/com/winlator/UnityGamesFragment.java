package com.winlator;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.winlator.container.Shortcut;
import com.winlator.contentdialog.ContentDialog;
import com.winlator.contentdialog.UnityGameSettingsDialog;
import com.winlator.core.AppUtils;
import com.winlator.core.Callback;
import com.winlator.core.PreloaderDialog;
import com.winlator.unity.UnityGame;
import com.winlator.unity.UnityGameScanner;
import com.winlator.unity.UnityGameStore;
import com.winlator.unity.UnityLauncher;
import com.winlator.win32.PEParser;
import com.winlator.xenvironment.RootFS;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class UnityGamesFragment extends Fragment {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private RecyclerView recyclerView;
    private TextView statusTextView;
    private PreloaderDialog preloaderDialog;
    private UnityGameStore store;
    private boolean scanning = false;
    private boolean preparing = false;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setHasOptionsMenu(true);
        preloaderDialog = new PreloaderDialog(getActivity());
        store = new UnityGameStore(new File(getContext().getFilesDir(), "unity-games"));
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.unity_games_fragment, container, false);
        Context context = view.getContext();
        statusTextView = view.findViewById(R.id.TVStatus);
        recyclerView = view.findViewById(R.id.RecyclerView);
        recyclerView.setLayoutManager(new LinearLayoutManager(context));

        DividerItemDecoration itemDecoration = new DividerItemDecoration(context, DividerItemDecoration.VERTICAL);
        itemDecoration.setDrawable(ContextCompat.getDrawable(context, R.drawable.list_item_divider));
        recyclerView.addItemDecoration(itemDecoration);
        return view;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        ((AppCompatActivity)getActivity()).getSupportActionBar().setTitle(R.string.unity_games);
        scan();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        setSubtitle(null);
        recyclerView = null;
        statusTextView = null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        preloaderDialog.close();
        executor.shutdown();
    }

    @Override
    public void onCreateOptionsMenu(@NonNull Menu menu, MenuInflater menuInflater) {
        menuInflater.inflate(R.menu.unity_games_menu, menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem menuItem) {
        if (menuItem.getItemId() == R.id.menu_item_refresh) {
            scan();
            return true;
        }
        else return super.onOptionsItemSelected(menuItem);
    }

    /** Looks for games in the shared storage and memory cards. The games of the last scan are shown until it is finished. */
    public void scan() {
        if (scanning || recyclerView == null) return;
        scanning = true;
        RecyclerView.Adapter<?> adapter = recyclerView.getAdapter();
        final boolean listIsEmpty = adapter == null || adapter.getItemCount() == 0;
        if (listIsEmpty) {
            showStatus(R.string.searching_unity_games);
        }
        else setSubtitle(getString(R.string.searching_unity_games));

        final Handler handler = new Handler(Looper.getMainLooper());
        final LinkedHashSet<File> volumeRoots = getVolumeRoots();
        executor.execute(() -> {
            if (listIsEmpty) {
                final Map<UnityGame, byte[]> savedGames = store.load();
                if (!savedGames.isEmpty()) handler.post(() -> showGames(savedGames, true));
            }

            final Map<UnityGame, byte[]> games = new LinkedHashMap<>();
            for (UnityGame game : UnityGameScanner.scan(volumeRoots)) games.put(game, extractIcon(game));
            if (!games.isEmpty()) store.save(games);

            handler.post(() -> {
                scanning = false;
                showGames(games, false);
            });
        });
    }

    private static byte[] extractIcon(UnityGame game) {
        ByteArrayOutputStream outStream = new ByteArrayOutputStream();
        try {
            Bitmap icon = PEParser.extractIcon(game.executable);
            if (icon != null) icon.compress(Bitmap.CompressFormat.PNG, 100, outStream);
        }
        catch (RuntimeException e) {
            // A damaged icon must not hide the game.
        }
        return outStream.toByteArray();
    }

    private void showGames(Map<UnityGame, byte[]> games, boolean stillSearching) {
        if (recyclerView == null) return;
        setSubtitle(stillSearching ? getString(R.string.searching_unity_games) : null);

        // The list keeps its scroll position if nothing has changed.
        GamesAdapter adapter = (GamesAdapter)recyclerView.getAdapter();
        if (adapter == null || !adapter.hasSameGames(games)) recyclerView.setAdapter(new GamesAdapter(games));

        if (games.isEmpty()) {
            showStatus(R.string.no_unity_games_found);
        }
        else statusTextView.setVisibility(View.GONE);
    }

    private void setSubtitle(String text) {
        ((AppCompatActivity)getActivity()).getSupportActionBar().setSubtitle(text);
    }

    private void showStatus(int textResId) {
        statusTextView.setText(textResId);
        statusTextView.setVisibility(View.VISIBLE);
    }

    private LinkedHashSet<File> getVolumeRoots() {
        LinkedHashSet<File> roots = new LinkedHashSet<>();
        roots.add(Environment.getExternalStorageDirectory());
        for (File dir : getContext().getExternalFilesDirs(null)) {
            int index = dir != null ? dir.getPath().indexOf("/Android/data/") : -1;
            if (index > 0) roots.add(new File(dir.getPath().substring(0, index)));
        }
        return roots;
    }

    private void prepare(UnityGame game, Callback<Shortcut> callback) {
        Context context = getContext();
        if (preparing) return;
        if (!RootFS.find(context).isValid()) {
            AppUtils.showToast(context, R.string.system_files_are_not_installed);
            return;
        }

        preparing = true;
        UnityLauncher launcher = new UnityLauncher(context);
        if (!launcher.hasContainer()) preloaderDialog.show(R.string.preparing_unity_environment);
        launcher.prepare(game, (shortcut) -> {
            preparing = false;
            preloaderDialog.close();
            if (!isAdded()) return;
            if (shortcut != null) {
                callback.call(shortcut);
            }
            else AppUtils.showToast(getContext(), R.string.unable_to_prepare_game);
        });
    }

    private void run(UnityGame game) {
        if (game.architecture == UnityGame.Architecture.UNSUPPORTED) {
            ContentDialog.alert(getContext(), R.string.unity_warning_architecture, null);
        }
        else if (game.hasAntiCheat) {
            ContentDialog.confirm(getContext(), R.string.unity_warning_anti_cheat, () -> start(game));
        }
        else if (game.usesSteam) {
            ContentDialog.confirm(getContext(), R.string.unity_warning_steam, () -> start(game));
        }
        else start(game);
    }

    private void start(UnityGame game) {
        prepare(game, (shortcut) -> {
            Intent intent = new Intent(getContext(), XServerDisplayActivity.class);
            intent.putExtra("container_id", shortcut.container.id);
            intent.putExtra("shortcut_path", shortcut.file.getPath());
            startActivity(intent);
        });
    }

    private String getDescription(UnityGame game) {
        String version = game.unityVersion != null ? "Unity "+game.unityVersion : "Unity";
        String backend = game.scriptingBackend == UnityGame.ScriptingBackend.IL2CPP ? "IL2CPP" : "Mono";
        int architectureResId;
        switch (game.architecture) {
            case X86: architectureResId = R.string.architecture_32_bit; break;
            case X86_64: architectureResId = R.string.architecture_64_bit; break;
            default: architectureResId = R.string.architecture_unsupported; break;
        }
        return version+" · "+getString(architectureResId)+" · "+backend;
    }

    private class GamesAdapter extends RecyclerView.Adapter<GamesAdapter.ViewHolder> {
        private final List<UnityGame> data;
        private final Map<UnityGame, byte[]> icons;

        private class ViewHolder extends RecyclerView.ViewHolder {
            private final ImageView imageView;
            private final TextView title;
            private final TextView subtitle;
            private final ImageView runButton;
            private final ImageView settingsButton;

            private ViewHolder(View view) {
                super(view);
                imageView = view.findViewById(R.id.ImageView);
                title = view.findViewById(R.id.TVTitle);
                subtitle = view.findViewById(R.id.TVSubtitle);
                runButton = view.findViewById(R.id.BTRun);
                settingsButton = view.findViewById(R.id.BTMenu);
            }
        }

        private GamesAdapter(Map<UnityGame, byte[]> games) {
            data = new ArrayList<>(games.keySet());
            icons = games;
        }

        private boolean hasSameGames(Map<UnityGame, byte[]> games) {
            return data.equals(new ArrayList<>(games.keySet()));
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ViewHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.file_list_item, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            final UnityGame game = data.get(position);
            byte[] icon = icons.get(game);
            if (icon != null && icon.length > 0) {
                holder.imageView.setImageBitmap(BitmapFactory.decodeByteArray(icon, 0, icon.length));
            }
            else holder.imageView.setImageResource(R.drawable.container_file_link);

            holder.title.setText(game.getName());
            holder.subtitle.setText(getDescription(game));

            holder.runButton.setContentDescription(getString(R.string.run));
            holder.settingsButton.setContentDescription(getString(R.string.settings));
            holder.imageView.setOnClickListener((v) -> run(game));
            holder.runButton.setOnClickListener((v) -> run(game));
            holder.settingsButton.setOnClickListener((v) ->
                prepare(game, (shortcut) -> (new UnityGameSettingsDialog(getContext(), shortcut)).show()));
        }

        @Override
        public int getItemCount() {
            return data.size();
        }
    }
}
