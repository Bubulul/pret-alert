package ro.pretalert;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Primește linkuri din „Distribuie” (browser, aplicația eMAG etc.)
 * și le deschide în browserul din Preț Alert.
 */
public class AddProductActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String url = extractUrl(getIntent());
        if (url == null) {
            Toast.makeText(this, "Nu am găsit niciun link în ce ai distribuit.", Toast.LENGTH_LONG).show();
        } else {
            Intent i = new Intent(this, ProductActivity.class);
            i.putExtra(ProductActivity.EXTRA_URL, url);
            startActivity(i);
        }
        finish();
    }

    static String extractUrl(Intent intent) {
        if (intent == null) return null;
        String s = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (s == null) return null;
        Matcher m = Pattern.compile("https?://[^\\s\"'<>]+").matcher(s);
        return m.find() ? m.group() : null;
    }
}
