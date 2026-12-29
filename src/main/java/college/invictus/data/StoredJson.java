package college.invictus.data;

import java.util.List;
import java.util.Map;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Empty collections are explicit [] and {} in the database. Invalid JSON is never an empty form. */
public final class StoredJson {
  private StoredJson() {}

  public static <T> T read(JsonMapper json, String raw, TypeReference<T> type, String record) {
    if (raw == null || raw.isBlank()) throw new StoredDataException(record);
    try {
      T value = json.readValue(raw, type);
      if (value == null
          || value instanceof List<?> list && list.stream().anyMatch(java.util.Objects::isNull)
          || value instanceof Map<?, ?> map && map.containsValue(null)) {
        throw new StoredDataException(record);
      }
      return value;
    } catch (JacksonException | IllegalArgumentException invalid) {
      throw new StoredDataException(record);
    }
  }

  static <E extends Enum<E>> E option(Class<E> type, String raw) {
    if (raw != null) {
      try {
        return Enum.valueOf(type, raw);
      } catch (IllegalArgumentException invalid) {
        // The stored value must not change the rules to instant acceptance or an optional upload.
      }
    }
    throw new StoredDataException(type.getSimpleName());
  }
}
