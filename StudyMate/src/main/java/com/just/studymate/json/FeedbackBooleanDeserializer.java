package com.just.studymate.json;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;

import java.io.IOException;

/** 练习掌握反馈兼容布尔值及 0/1，拒绝其他数值被自动转换为 true。 */
public class FeedbackBooleanDeserializer extends JsonDeserializer<Boolean> {

    @Override
    public Boolean deserialize(JsonParser parser, DeserializationContext context) throws IOException {
        JsonToken token = parser.currentToken();
        if (token == JsonToken.VALUE_TRUE || token == JsonToken.VALUE_FALSE) {
            return parser.getBooleanValue();
        }
        if (token == JsonToken.VALUE_NUMBER_INT) {
            String value = parser.getText();
            if ("0".equals(value) || "1".equals(value)) {
                return "1".equals(value);
            }
        }
        if (token == JsonToken.VALUE_STRING) {
            String value = parser.getText().trim();
            if ("true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value)) {
                return Boolean.valueOf(value);
            }
            if (value.isEmpty()) {
                return null;
            }
        }
        return (Boolean) context.handleUnexpectedToken(Boolean.class, parser);
    }
}
