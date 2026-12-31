package com.osfans.mcpdict;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.Button;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.preference.ListPreference;
import androidx.preference.ListPreferenceDialogFragmentCompat;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.osfans.mcpdict.Orth.Orthography;
import com.osfans.mcpdict.Util.FontUtil;
import com.osfans.mcpdict.Util.Pref;
import com.osfans.mcpdict.Util.App;
import com.osfans.mcpdict.audio.IpaSpeechPlayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

public class SettingsActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        App.setLocale();
        App.setActivityTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.settings);
        Toolbar toolbar = findViewById(R.id.settings_toolbar);
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        if (savedInstanceState != null) return;
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.settings_container, new SettingsFragment())
                .commit();

    }

    public static class DivisionDialog extends ListPreferenceDialogFragmentCompat {
        static DivisionDialog forKey(String key) {
            DivisionDialog dialog = new DivisionDialog();
            Bundle args = new Bundle();
            args.putString(ARG_KEY, key);
            dialog.setArguments(args);
            return dialog;
        }

        @Override
        protected void onPrepareDialogBuilder(@NonNull AlertDialog.Builder builder) {
            super.onPrepareDialogBuilder(builder);
            builder.setNeutralButton(R.string.yindian_division_help, null);
        }

        @Override
        public void onStart() {
            super.onStart();
            // Install the listener after show() so reading help leaves the picker open.
            Button link = ((AlertDialog) requireDialog()).getButton(AlertDialog.BUTTON_NEUTRAL);
            link.setPaintFlags(link.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
            link.setTextColor(link.getLinkTextColors());
            link.setOnClickListener(view -> App.divisionHelp(requireContext()));
        }
    }

    public static class SettingsFragment extends PreferenceFragmentCompat implements SharedPreferences.OnSharedPreferenceChangeListener {
        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            setPreferencesFromResource(R.xml.preferences, rootKey);
            Preference voice = findPreference(getString(R.string.pref_key_ipa_voice));
            if (voice != null) voice.setVisible(IpaSpeechPlayer.isAvailable(requireActivity()));
            ListPreference lp = findPreference(getString(R.string.pref_key_fq));
            String[] entries = DB.getFqColumns();
            if (entries != null && lp != null) {
                String[] titles = new String[entries.length];
                for (int i = 0; i < entries.length; i++) titles[i] = DB.divisionTitle(entries[i]);
                lp.setEntries(titles);
                lp.setEntryValues(entries);
            }
            lp = findPreference(getString(R.string.pref_key_font));
            if (lp == null) return;
            List<String> packages = FontUtil.getFontPackages();
            if (packages.isEmpty()) return;
            List<String> l = new ArrayList<>();
            l.addAll(Arrays.asList(getResources().getStringArray(R.array.pref_entries_font)));
            l.addAll(FontUtil.getFontNames(packages, false));
            lp.setEntries(l.toArray(new String[0]));
            l.clear();
            l.addAll(Arrays.asList(getResources().getStringArray(R.array.pref_values_font)));
            l.addAll(FontUtil.getFontNames(packages, true));
            lp.setEntryValues(l.toArray(new String[0]));
        }

        @Override
        public void onDisplayPreferenceDialog(@NonNull Preference preference) {
            if (!getString(R.string.pref_key_fq).equals(preference.getKey())) {
                super.onDisplayPreferenceDialog(preference);
                return;
            }
            String tag = "division_picker";
            if (getParentFragmentManager().findFragmentByTag(tag) != null) return;
            DivisionDialog dialog = DivisionDialog.forKey(preference.getKey());
            dialog.setTargetFragment(this, 0);
            dialog.show(getParentFragmentManager(), tag);
        }

        @Override
        public void onResume() {
            super.onResume();
            Objects.requireNonNull(getPreferenceManager().getSharedPreferences()).registerOnSharedPreferenceChangeListener(this);

        }

        @Override
        public void onPause() {
            Objects.requireNonNull(getPreferenceManager().getSharedPreferences()).unregisterOnSharedPreferenceChangeListener(this);
            super.onPause();
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String s) {
            if (TextUtils.isEmpty(s)) return;
            if (s.contentEquals(getString(R.string.pref_key_fq)) || s.contentEquals(getString(R.string.pref_key_locale)) || s.contentEquals(getString(R.string.pref_key_font))) {
                if (s.contentEquals(getString(R.string.pref_key_font)) || s.contentEquals(getString(R.string.pref_key_locale))) FontUtil.refreshTypeface();
                Intent intent = new Intent(getContext(), MainActivity.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
            } else if (s.contentEquals(getString(R.string.pref_key_tone_display)) || s.contentEquals(getString(R.string.pref_key_tone_value_display))) {
                Orthography.setToneStyle(Pref.getToneStyle(R.string.pref_key_tone_display));
                Orthography.setToneValueStyle(Pref.getToneStyle(R.string.pref_key_tone_value_display));
            } // TODO: R.string.pref_key_format restart
        }
    }
}
