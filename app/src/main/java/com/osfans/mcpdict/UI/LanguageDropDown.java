package com.osfans.mcpdict.UI;

import android.content.Context;
import android.util.AttributeSet;

import androidx.appcompat.widget.AppCompatAutoCompleteTextView;

public class LanguageDropDown extends AppCompatAutoCompleteTextView {
    public LanguageDropDown(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    // AutoCompleteTextView clamps the threshold to one. Clearing the query should list all languages.
    @Override public boolean enoughToFilter() {
        return true;
    }
}
