package wsa.llwvm.feature;

import com.google.gson.JsonObject;
import com.google.gson.stream.JsonWriter;
import java.io.IOException;

public interface Serializable {
   void apply(JsonObject var1) throws IOException;

   void save(JsonWriter var1) throws IOException;
}
