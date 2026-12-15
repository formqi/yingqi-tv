package local.footballroom.tv;

import java.util.*;
import android.content.SharedPreferences;
import org.json.*;

final class FavoriteStore {
    static void save(SharedPreferences preferences,Set<String> saved,Map<String,String> customNames,Map<String,String> automaticNames) {
        preferences.edit()
                .putString("links",new JSONArray(saved).toString())
                .putString("favoriteCustomNames",new JSONObject(customNames).toString())
                .putString("favoriteAutomaticNames",new JSONObject(automaticNames).toString())
                .apply();
    }

}
