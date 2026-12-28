package com.finedge.common.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

@Component
public class EventReader {

    private final ObjectMapper json;

    EventReader(ObjectMapper json) {
        this.json = json;
    }

    public EventEnvelope read(String message) {
        try {
            EventEnvelope event = json.readValue(message, EventEnvelope.class);
            if (event == null || event.id() == null || event.type() == null || event.data() == null) {
                throw new UnreadableEventException("The event has no id, type or data", null);
            }
            return event;
        } catch (JsonProcessingException ex) {
            throw new UnreadableEventException("The event is not valid JSON", ex);
        }
    }

    public <T> T data(EventEnvelope event, Class<T> type) {
        try {
            return json.treeToValue(event.data(), type);
        } catch (JsonProcessingException ex) {
            throw new UnreadableEventException("The data does not fit " + type.getSimpleName(), ex);
        }
    }
}
