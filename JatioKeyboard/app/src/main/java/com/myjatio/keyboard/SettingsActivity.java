package com.myjatio.keyboard;

import android.os.Bundle;
import android.preference.PreferenceActivity;
import android.view.MenuItem;

/** One settings page; the page comes from the "screen" extra. Values go to jatio_kb. */
@SuppressWarnings("deprecation")
public class SettingsActivity extends PreferenceActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getPreferenceManager().setSharedPreferencesName("jatio_kb");
        String screen = getIntent().getStringExtra("screen");
        if ("appearance".equals(screen)) {
            setTitle("Appearance & Layouts");
            addPreferencesFromResource(R.xml.prefs_appearance);
        } else if ("advanced".equals(screen)) {
            setTitle("Advanced");
            addPreferencesFromResource(R.xml.prefs_advanced);
        } else {
            setTitle("Preferences");
            addPreferencesFromResource(R.xml.prefs_preferences);
        }
        if (getActionBar() != null) getActionBar().setDisplayHomeAsUpEnabled(true);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
