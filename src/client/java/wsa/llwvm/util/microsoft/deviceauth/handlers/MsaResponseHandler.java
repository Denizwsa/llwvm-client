package wsa.llwvm.util.microsoft.deviceauth.handlers;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import org.apache.http.HttpEntity;
import org.apache.http.HttpResponse;
import org.apache.http.StatusLine;
import org.apache.http.client.HttpResponseException;
import org.apache.http.client.ResponseHandler;
import org.apache.http.entity.ContentType;
import org.apache.http.util.EntityUtils;

public final class MsaResponseHandler implements ResponseHandler<JsonObject> {
   private static final Gson GSON = new Gson();

   public JsonObject handleResponse(HttpResponse response) throws IOException {
      StatusLine statusLine = response.getStatusLine();
      HttpEntity entity = response.getEntity();
      String body = entity == null ? null : EntityUtils.toString(entity);
      if (statusLine.getStatusCode() >= 300) {
         if (body != null && ContentType.getOrDefault(entity).getMimeType().equals(ContentType.APPLICATION_JSON.getMimeType())) {
            JsonObject obj = (JsonObject)GSON.fromJson(body, JsonElement.class);
            if (obj.has("error") && obj.has("error_description")) {
               throw new HttpResponseException(statusLine.getStatusCode(), obj.get("error").getAsString() + ": " + obj.get("error_description").getAsString());
            }
         }

         throw new HttpResponseException(statusLine.getStatusCode(), statusLine.getReasonPhrase());
      } else {
         return (JsonObject)GSON.fromJson(body, JsonElement.class);
      }
   }
}
