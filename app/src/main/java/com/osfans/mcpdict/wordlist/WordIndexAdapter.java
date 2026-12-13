package com.osfans.mcpdict.wordlist;

import android.database.Cursor;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.osfans.mcpdict.R;
import com.osfans.mcpdict.Util.FontUtil;

import java.util.ArrayList;
import java.util.List;

/** 詞表結果上方的詞頭索引。 */
public class WordIndexAdapter
        extends RecyclerView.Adapter<WordIndexAdapter.ViewHolder> {

    private final List<String> words = new ArrayList<>();
    private final List<Integer> positions = new ArrayList<>();
    private final RecyclerView resultView;

    public WordIndexAdapter(RecyclerView resultView) {
        this.resultView = resultView;
    }

    public void changeCursor(Cursor cursor) {
        words.clear();
        positions.clear();

        String last = null;
        if (cursor != null) {
            for (cursor.moveToFirst(); !cursor.isAfterLast(); cursor.moveToNext()) {
                String word = cursor.getString(WordDB.COL_WORD);
                if (!word.equals(last)) {
                    words.add(word);
                    positions.add(cursor.getPosition());
                    last = word;
                }
            }
        }
        notifyDataSetChanged();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView word;
        final TextView ipa;

        ViewHolder(View view) {
            super(view);
            word = view.findViewById(R.id.hz);
            ipa = view.findViewById(R.id.ipa);

            word.setTextAppearance(R.style.FontDetail);
            FontUtil.setTypeface(word);
            FontUtil.setTypeface(ipa);
            ipa.setVisibility(View.GONE);
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.index_item, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.word.setText(words.get(position));
        holder.itemView.setOnClickListener(
                v -> resultView.scrollToPosition(positions.get(position))
        );
    }

    @Override
    public int getItemCount() {
        return words.size();
    }
}
