package cz.voxelsoftworks.vcstudio;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.Arrays;

/** Projects: every add-on project is a folder in the app's files. */
public class MainActivity extends Activity {
    private LinearLayout list;

    static File projectsDir(Activity a) {
        File d = new File(a.getFilesDir(), "projects");
        d.mkdirs();
        return d;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout col = Ui.column(this);
        col.addView(Ui.title(this, "VC Addon Studio"));
        col.addView(Ui.text(this, "Make blocks, items and recipes for VoxelCraft.", 15, Ui.DIM));
        col.addView(Ui.button(this, "+ New add-on", Ui.GREEN, v -> newProject()));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list);
        TextView foot = Ui.text(this, "Prototype 0.1 · VoxelSoftworks", 12, Ui.DIM);
        foot.setPadding(0, Ui.dp(this, 24), 0, 0);
        col.addView(foot);
        sv.addView(col);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        list.removeAllViews();
        File[] dirs = projectsDir(this).listFiles(File::isDirectory);
        if (dirs == null || dirs.length == 0) {
            list.addView(Ui.card(this, Ui.text(this, "No add-ons yet. Tap + New add-on.", 15, Ui.DIM)));
            return;
        }
        Arrays.sort(dirs);
        for (File d : dirs) {
            Project p = Project.open(d);
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.addView(Ui.text(this, p.name(), 18, Ui.TEXT));
            c.addView(Ui.text(this, p.namespace() + " · " + p.blocks().length() + " blocks · " + p.items().length() + " items", 13, Ui.DIM));
            android.view.View card = Ui.card(this, c);
            card.setOnClickListener(v -> startActivity(new Intent(this, ProjectActivity.class).putExtra("dir", d.getAbsolutePath())));
            card.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this).setTitle("Delete " + p.name() + "?")
                        .setMessage("The project folder will be deleted. Built .vcaddon files stay.")
                        .setPositiveButton("Delete", (x, y) -> { Project.deleteTree(d); refresh(); })
                        .setNegativeButton("Cancel", null).show();
                return true;
            });
            list.addView(card);
        }
    }

    private void newProject() {
        LinearLayout f = Ui.column(this);
        EditText name = Ui.field(this, f, "Name", "My Add-on", false);
        EditText ns = Ui.field(this, f, "Namespace (a-z, 0-9, _)", "my_addon", false);
        new AlertDialog.Builder(this).setTitle("New add-on").setView(f)
                .setPositiveButton("Create", (x, y) -> {
                    String n = ns.getText().toString().trim();
                    File dir = new File(projectsDir(this), n);
                    if (dir.exists()) { toast("A project with this namespace already exists."); return; }
                    String err = Core.create(dir.getAbsolutePath(), n, name.getText().toString().trim());
                    if (!err.isEmpty()) { toast(err); return; }
                    startActivity(new Intent(this, ProjectActivity.class).putExtra("dir", dir.getAbsolutePath()));
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
