package io.mininxd.nfsu2;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONObject;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Separate launcher entry for managing NFSU2 car/mod packages.
 *
 * Imported archives are kept intact in Mods/Inbox. The activity deliberately does not
 * apply Installer.end scripts or overwrite game databases: add-on installation requires
 * the Binary/Endscript and Unlimiter runtime pipeline, which must be validated separately.
 */
public final class ModsActivity extends Activity {
    private static final int REQUEST_IMPORT = 701;
    private static final int BG = Color.rgb(13, 13, 13);
    private static final int PANEL = Color.rgb(28, 28, 28);
    private static final int ACCENT = Color.rgb(200, 240, 136);
    private static final int MUTED = Color.rgb(185, 185, 185);

    private LinearLayout list;
    private TextView status;
    private File inbox;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        buildUi();
        resolveInbox();
        refresh();
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable shape(int color, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(12));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(size);
        v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return v;
    }

    private Button button(String value) {
        Button b = new Button(this);
        b.setText(value);
        b.setTextColor(Color.BLACK);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setBackground(shape(ACCENT, 0));
        return b;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(20), dp(18), dp(14));
        root.setBackgroundColor(BG);

        TextView title = text("NFSU2 Mods Loader", 24, Color.WHITE, true);
        root.addView(title);

        TextView subtitle = text("Import ASI plugins or inspect car add-on ZIPs", 13, MUTED, false);
        LinearLayout.LayoutParams sub = new LinearLayout.LayoutParams(-1, -2);
        sub.topMargin = dp(4);
        root.addView(subtitle, sub);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button add = button("Import .ASI / ZIP");
        add.setOnClickListener(v -> chooseArchive());
        actions.addView(add, new LinearLayout.LayoutParams(0, dp(48), 1f));
        Button backup = button("Backup / Restore");
        backup.setOnClickListener(v -> backupRestoreDialog());
        LinearLayout.LayoutParams backupLp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        backupLp.leftMargin = dp(8);
        actions.addView(backup, backupLp);
        Button reload = button("Refresh");
        reload.setOnClickListener(v -> refresh());
        LinearLayout.LayoutParams reloadLp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        reloadLp.leftMargin = dp(8);
        actions.addView(reload, reloadLp);
        LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(-1, -2);
        actionsLp.topMargin = dp(18);
        root.addView(actions, actionsLp);

        status = text("", 12, MUTED, false);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(-1, -2);
        statusLp.topMargin = dp(12);
        root.addView(status, statusLp);

        ScrollView scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        scrollLp.topMargin = dp(12);
        root.addView(scroll, scrollLp);

        TextView foot = text("Imported .ASI files go to scripts/ and are tried on the next launch when the ASI Loader is enabled. ZIP car packages are stored and inspected only; they are not installed.", 11, MUTED, false);
        LinearLayout.LayoutParams footLp = new LinearLayout.LayoutParams(-1, -2);
        footLp.topMargin = dp(10);
        root.addView(foot, footLp);

        setContentView(root);
    }

    private void resolveInbox() {
        File game = LauncherActivity.gameRoot(this);
        if (game == null || !game.isDirectory()) {
            inbox = null;
            return;
        }
        inbox = new File(new File(game, "Mods"), "Inbox");
        if (!inbox.isDirectory()) inbox.mkdirs();
    }

    private void chooseArchive() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {
                "application/zip", "application/x-zip-compressed", "application/octet-stream",
                "application/x-msdownload", "application/vnd.microsoft.portable-executable"
        });
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, REQUEST_IMPORT);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != REQUEST_IMPORT || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        String name = displayName(uri);
        if (name != null && name.toLowerCase(Locale.ROOT).endsWith(".asi")) {
            File game = LauncherActivity.gameRoot(this);
            if (game == null || !game.isDirectory()) {
                message("Game folder not found", "Open NFSU2 Revived and select the folder containing SPEED2.EXE first.");
                return;
            }
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                File installed = AsiPluginImport.install(in, new File(game, "scripts"), name);
                message("ASI plugin imported", installed.getAbsolutePath()
                        + "\n\nThe Android ASI Loader will try it on the next game launch when enabled. Compatibility depends on its Windows API usage and the game version.");
            } catch (Exception e) {
                message("ASI import failed", e.getMessage() == null ? e.toString() : e.getMessage());
            }
            return;
        }
        if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            message("Unsupported file", "Select a .ASI plugin or a .zip car package.");
            return;
        }
        resolveInbox();
        if (inbox == null) {
            message("Game folder not found", "Open NFSU2 Revived and select the folder containing SPEED2.EXE first.");
            return;
        }
        File target = uniqueFile(name);
        try (InputStream in = getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(target)) {
            if (in == null) throw new IllegalStateException("Cannot read selected file");
            byte[] buffer = new byte[32768];
            long total = 0;
            int n;
            while ((n = in.read(buffer)) != -1) {
                total += n;
                if (total > 1024L * 1024L * 1024L) throw new IllegalStateException("Archive exceeds 1 GB");
                out.write(buffer, 0, n);
            }
            String report = inspect(target);
            message("Package imported", name + "\n\n" + report + "\n\nSaved in: " + target.getAbsolutePath());
            refresh();
        } catch (Throwable e) {
            if (target.exists()) target.delete();
            message("Import failed", e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }

    private String displayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) return c.getString(i);
            }
        } catch (Throwable ignored) {}
        String last = uri.getLastPathSegment();
        return last == null ? "car-pack.zip" : last;
    }

    private File uniqueFile(String name) {
        String safe = name.replaceAll("[^A-Za-z0-9._ -]", "_").trim();
        if (safe.isEmpty()) safe = "car-pack.zip";
        File f = new File(inbox, safe);
        int n = 2;
        while (f.exists()) {
            int dot = safe.toLowerCase(Locale.ROOT).endsWith(".zip") ? safe.length() - 4 : safe.length();
            f = new File(inbox, safe.substring(0, dot) + " (" + n++ + ")" + safe.substring(dot));
        }
        return f;
    }

    private String inspect(File archive) throws Exception {
        boolean installer = false, carGeometry = false, carFolder = false, unlimiter = false;
        int entries = 0;
        long expandedBytes = 0;
        Set<String> scriptPaths = new HashSet<>();
        Set<String> launcherPaths = new HashSet<>();
        Set<String> commands = new java.util.TreeSet<>();
        Set<String> unknownCommands = new java.util.TreeSet<>();
        Set<String> dataTargets = new java.util.TreeSet<>();
        Set<String> fileTargets = new java.util.TreeSet<>();
        StringBuilder scriptWarnings = new StringBuilder();

        try (ZipFile zip = new ZipFile(archive)) {
            Enumeration<? extends ZipEntry> all = zip.entries();
            while (all.hasMoreElements()) {
                ZipEntry e = all.nextElement();
                if (++entries > 100000) throw new IllegalStateException("Archive contains too many entries");
                if (e.getSize() > 0) {
                    expandedBytes += e.getSize();
                    if (expandedBytes > 1024L * 1024L * 1024L)
                        throw new IllegalStateException("Expanded archive exceeds 1 GB safety limit");
                }
                String p = normalizeArchivePath(e.getName());
                String lower = p.toLowerCase(Locale.ROOT);
                if (lower.endsWith("/installer.end") || lower.equals("installer.end")
                        || lower.endsWith("/install.end") || lower.equals("install.end")) {
                    installer = true;
                    scriptPaths.add(p);
                }
                if (lower.endsWith(".endlauncher")) {
                    installer = true;
                    launcherPaths.add(p);
                }
                if (lower.endsWith(".end") || lower.endsWith(".endscript"))
                    scriptPaths.add(p);
                if (lower.endsWith("/geometry.bin") || lower.equals("geometry.bin")) carGeometry = true;
                if (lower.contains("nfsu2unlimiter") || lower.endsWith("/unlimiter.asi")) unlimiter = true;
                if (lower.startsWith("cars/") || lower.contains("/cars/")) carFolder = true;
            }

            String rootScript = scriptPaths.stream()
                .filter(p -> p.toLowerCase(Locale.ROOT).endsWith("/installer.end")
                        || p.equalsIgnoreCase("installer.end")
                        || p.toLowerCase(Locale.ROOT).endsWith("/install.end")
                        || p.equalsIgnoreCase("install.end"))
                .findFirst().orElse(scriptPaths.isEmpty() ? "" : scriptPaths.iterator().next());
        // .endlauncher is JSON metadata, not an Endscript command file.
        // Resolve its declared Endscript entry relative to the launcher file.
        for (String launcher : launcherPaths) {
            ZipEntry launchEntry = zip.getEntry(launcher);
            if (launchEntry == null) continue;
            if (launchEntry.getSize() > 2L * 1024L * 1024L)
                throw new IllegalStateException("Launcher metadata is larger than 2 MB: " + launcher);
            try (InputStream launchIn = zip.getInputStream(launchEntry)) {
                ByteArrayOutputStream launchBytes = new ByteArrayOutputStream();
                byte[] launchBuffer = new byte[8192];
                int launchRead;
                while ((launchRead = launchIn.read(launchBuffer)) != -1) {
                    if (launchBytes.size() + launchRead > 2L * 1024L * 1024L)
                        throw new IllegalStateException("Launcher metadata is too large: " + launcher);
                    launchBytes.write(launchBuffer, 0, launchRead);
                }
                JSONObject metadata = new JSONObject(new String(launchBytes.toByteArray(), StandardCharsets.UTF_8));
                String declared = metadata.optString("Endscript", "").trim();
                if (!declared.isEmpty()) {
                    String base = launcher.contains("/") ? launcher.substring(0, launcher.lastIndexOf('/')) : "";
                    String resolved = resolveArchiveInclude(base, declared);
                    ZipEntry target = resolved == null ? null : zip.getEntry(resolved);
                    if (target == null && resolved != null) {
                        Enumeration<? extends ZipEntry> candidates = zip.entries();
                        while (candidates.hasMoreElements()) {
                            ZipEntry candidate = candidates.nextElement();
                            if (normalizeArchivePath(candidate.getName()).equalsIgnoreCase(resolved)) {
                                target = candidate;
                                break;
                            }
                        }
                    }
                    if (target == null) {
                        scriptWarnings.append("\n- ").append(launcher)
                                .append(" declares a missing or unsafe Endscript: ").append(declared);
                    } else if (!target.isDirectory()) {
                        String targetPath = normalizeArchivePath(target.getName());
                        if (!scriptPaths.contains(targetPath)) scriptPaths.add(targetPath);
                    }
                }
            }
        }
        List<String> pendingScripts = new ArrayList<>(scriptPaths);
        Set<String> scannedScripts = new HashSet<>();
        for (int scriptIndex = 0; scriptIndex < pendingScripts.size(); scriptIndex++) {
            String script = pendingScripts.get(scriptIndex);
            String scriptBase = script.contains("/") ? script.substring(0, script.lastIndexOf('/')) : "";
            if (!scannedScripts.add(script.toLowerCase(Locale.ROOT))) continue;
            ZipEntry entry = zip.getEntry(script);
            if (entry == null) {
                Enumeration<? extends ZipEntry> retry = zip.entries();
                while (retry.hasMoreElements()) {
                    ZipEntry candidate = retry.nextElement();
                    if (normalizeArchivePath(candidate.getName()).equalsIgnoreCase(script)) { entry = candidate; break; }
                }
            }
            if (entry == null || entry.isDirectory()) continue;
            if (entry.getSize() > 2L * 1024L * 1024L)
                throw new IllegalStateException("Installer script is larger than 2 MB: " + script);
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    zip.getInputStream(entry), StandardCharsets.UTF_8))) {
                String line;
                int lineNo = 0;
                while ((line = reader.readLine()) != null) {
                    lineNo++;
                    if (lineNo > 50000) throw new IllegalStateException("Installer script has too many lines: " + script);
                    String trimmed = line.trim();
                    if (trimmed.isEmpty() || trimmed.startsWith("//") || trimmed.startsWith("#")
                            || trimmed.startsWith("{") || trimmed.startsWith("}")
                            || trimmed.equalsIgnoreCase("[VERSN2]") || trimmed.equalsIgnoreCase("[VERSN3]")) continue;
                    List<String> parts = EndscriptLineParser.split(trimmed);
                    if (parts.isEmpty()) continue;
                    String command = parts.get(0).toLowerCase(Locale.ROOT);
                    commands.add(command);
                    if (!isKnownEndscriptCommand(command)) unknownCommands.add(command);
                    if (command.equals("append")) {
                        String include = parts.size() > 1 ? parts.get(1).trim() : "";
                        String resolved = resolveArchiveInclude(scriptBase, include);
                        ZipEntry included = null;
                        if (resolved != null) {
                            included = zip.getEntry(resolved);
                            if (included == null) {
                                Enumeration<? extends ZipEntry> retry = zip.entries();
                                while (retry.hasMoreElements()) {
                                    ZipEntry candidate = retry.nextElement();
                                    if (normalizeArchivePath(candidate.getName()).equalsIgnoreCase(resolved)) {
                                        included = candidate; break;
                                    }
                                }
                            }
                        }
                        if (included == null || included.isDirectory()) {
                            scriptWarnings.append("\n- ").append(script).append(":").append(lineNo)
                                    .append(" append target is missing or unsafe: ").append(include);
                        } else {
                            String includedPath = normalizeArchivePath(included.getName());
                            if (!scannedScripts.contains(includedPath.toLowerCase(Locale.ROOT)))
                                pendingScripts.add(includedPath);
                        }
                    }
                    if (command.contains("inparts") || command.contains("collection")
                            || command.equals("import") || command.equals("import_all")
                            || command.contains("texture") || command.contains("ini")
                            || command.contains("string")) dataTargets.add(command);
                    EndscriptLineParser.collectFileTargets(parts, fileTargets);
                    if (command.equals("version") && parts.size() > 1)
                        scriptWarnings.append("\\n- Script version declaration: ").append(parts.get(1));
                }
            }
        }
        } // end ZipFile inspection scope

        StringBuilder out = new StringBuilder();
        if (installer) out.append("Add-On installer script detected.");
        else if (carGeometry || carFolder) out.append("Car data package detected; no primary Installer.end found.");
        else out.append("ZIP archive imported; car package type is not confirmed.");
        if (unlimiter) out.append("\nUnlimiter files detected.");
        out.append("\nZIP entries: ").append(entries);
        out.append("\nInstaller scripts: ").append(scriptPaths.size());
        if (!commands.isEmpty()) {
            out.append("\n\nEndscript command inventory (analysis only):");
            int shown = 0;
            for (String command : commands) {
                if (shown++ == 35) { out.append("\n…"); break; }
                out.append("\n• ").append(command);
            }
        }
        if (!unknownCommands.isEmpty())
            out.append("\nUnrecognized commands (compatibility review required): ").append(String.join(", ", unknownCommands));
        if (!dataTargets.isEmpty())
            out.append("\n\nCommands touching structured game data: ").append(String.join(", ", dataTargets));
        if (!fileTargets.isEmpty()) {
            out.append("\n\nFile targets identified (dry-run only):");
            int shownTargets = 0;
            for (String target : fileTargets) {
                if (shownTargets++ == 40) { out.append("\n…"); break; }
                out.append("\n• ").append(target);
            }
        }
        if (scriptWarnings.length() > 0) out.append("\n\nScript notes:").append(scriptWarnings);
        out.append("\n\nSafety: scripts are inspected as text only. Nothing is executed and no game file is changed.");
        out.append("\nNext requirement: a compatible Endscript runtime plus Unlimiter validation before installation.");
        return out.toString();
    }

    // Command names from the public Endscript command enum. This is a preflight check,
    // not an execution engine; recognition does not imply that Android can safely apply it.
    private boolean isKnownEndscriptCommand(String command) {
        return (" invalid empty game version append update_collection update_string update_texture "
                + "update_incareer add_collection add_string add_texture add_incareer "
                + "remove_collection remove_string remove_texture remove_incareer copy_collection "
                + "copy_texture copy_incareer replace_texture bind_textures add_or_update_string "
                + "add_or_replace_texture static import import_all new delete watermark create_file "
                + "create_folder erase_file erase_folder move_file move_folder generate directory "
                + "filecount capacity checkbox combobox if stop_errors unlock_memory speedreflect "
                + "unpack_stream pack_stream end infobox move_collection_up move_collection_down "
                + "move_collection_first move_collection_last add_or_update_ini add_ini update_ini "
                + "increase_collection decrease_collection discard add_inparts copy_inparts "
                + "remove_inparts update_inparts move_inparts reverse_inparts sort_inparts "
                + "replace_inparts clear_inparts add_attribute_inparts remove_attribute_inparts "
                + "update_attribute_inparts move_attribute_inparts reverse_attribute_inparts "
                + "sort_attribute_inparts add_custom_attribute_inparts update_custom_attribute_inparts "
                + "remove_ini missing_performance_configs").contains(" " + command + " ");
    }

    private String resolveArchiveInclude(String base, String include) {
        if (include == null || include.trim().isEmpty()) return null;
        String value = include.trim().replace('\\', '/');
        if (value.startsWith("/") || value.matches("^[A-Za-z]:.*")) return null;
        List<String> parts = new ArrayList<>();
        if (base != null && !base.isEmpty()) {
            for (String part : base.split("/")) if (!part.isEmpty() && !part.equals(".")) parts.add(part);
        }
        for (String part : value.split("/")) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (part.equals("..")) return null;
            parts.add(part);
        }
        return String.join("/", parts);
    }

    private String normalizeArchivePath(String value) {
        String p = value == null ? "" : value.replace('\\', '/');
        while (p.startsWith("./")) p = p.substring(2);
        return p;
    }


    private void backupRestoreDialog() {
        File game = LauncherActivity.gameRoot(this);
        File dir;
        try { dir = ModsBackup.directory(game); }
        catch (Throwable e) { message("Backup unavailable", e.getMessage()); return; }
        File[] backups = dir.listFiles((d, n) -> n.toLowerCase(Locale.ROOT).endsWith(".zip"));
        List<File> sorted = new ArrayList<>();
        if (backups != null) {
            Collections.addAll(sorted, backups);
            Collections.sort(sorted, Comparator.comparingLong(File::lastModified).reversed());
        }
        List<String> labels = new ArrayList<>();
        labels.add("Create full Add-On backup");
        for (File file : sorted) labels.add("Restore: " + file.getName());
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Game data safety")
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    if (which == 0) {
                        try {
                            File saved = ModsBackup.create(game);
                            message("Backup created", saved.getName() + "\n" +
                                    String.format(Locale.US, "%.1f MB", saved.length() / 1048576.0) +
                                    "\n\n" + saved.getAbsolutePath());
                        } catch (Throwable e) {
                            message("Backup failed", e.getMessage() == null ? e.toString() : e.getMessage());
                        }
                    } else {
                        File selected = sorted.get(which - 1);
                        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                                .setTitle("Restore GLOBAL backup?")
                                .setMessage("This restores GLOBAL, FRONTEND, LANGUAGES, CARS and scripts/UnlimiterData files from the selected snapshot. Current files with matching paths will be overwritten. Create a fresh backup first if you have made changes.\n\n" + selected.getName())
                                .setNegativeButton("Cancel", null)
                                .setPositiveButton("Restore", (d, w) -> {
                                    try {
                                        int count = ModsBackup.restore(game, selected);
                                        message("Restore completed", "Restored files: " + count);
                                    } catch (Throwable e) {
                                        message("Restore failed", e.getMessage() == null ? e.toString() : e.getMessage());
                                    }
                                }).show();
                    }
                }).show();
    }

    private void refresh() {
        resolveInbox();
        list.removeAllViews();
        if (inbox == null) {
            status.setText("Select the game folder from the main NFSU2 Revived launcher first.");
            return;
        }
        status.setText("Package library: " + inbox.getAbsolutePath());
        File[] files = inbox.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".zip"));
        if (files == null || files.length == 0) {
            TextView empty = text("No car packages imported yet.", 14, MUTED, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(36), 0, dp(36));
            list.addView(empty);
            return;
        }
        List<File> sorted = new ArrayList<>();
        Collections.addAll(sorted, files);
        Collections.sort(sorted, Comparator.comparingLong(File::lastModified).reversed());
        for (File f : sorted) addPackageRow(f);
    }

    private void addPackageRow(File archive) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(shape(PANEL, 0xFF333333));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(9);
        list.addView(card, lp);

        TextView name = text(archive.getName(), 15, Color.WHITE, true);
        card.addView(name);
        TextView size = text(String.format(Locale.US, "%.1f MB · Imported", archive.length() / 1048576.0), 11, MUTED, false);
        LinearLayout.LayoutParams sizeLp = new LinearLayout.LayoutParams(-1, -2);
        sizeLp.topMargin = dp(4);
        card.addView(size, sizeLp);
        Button details = button("Inspect package");
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(-1, dp(42));
        btnLp.topMargin = dp(8);
        card.addView(details, btnLp);
        details.setOnClickListener(v -> {
            try { message(archive.getName(), inspect(archive)); }
            catch (Throwable e) { message("Invalid ZIP", e.getMessage()); }
        });
        card.setOnLongClickListener(v -> {
            new AlertDialog.Builder(this).setTitle("Remove package?")
                    .setMessage("Delete " + archive.getName() + " from the imported package library?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete", (d, w) -> { archive.delete(); refresh(); })
                    .show();
            return true;
        });
    }

    private void message(String title, String body) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(body)
                .setPositiveButton("OK", null).show();
    }
}
