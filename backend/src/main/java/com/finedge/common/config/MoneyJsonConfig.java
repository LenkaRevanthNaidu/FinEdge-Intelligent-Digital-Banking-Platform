package com.finedge.common.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import io.swagger.v3.oas.models.media.StringSchema;
import java.io.IOException;
import java.math.BigDecimal;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Sends money as text, "1500.00", not as a JSON number. JavaScript turns JSON numbers into floating
 * point, which cannot hold every amount exactly. Requests may use either form.
 */
@Configuration
class MoneyJsonConfig {

    static {
        SpringDocUtils.getConfig().replaceWithSchema(BigDecimal.class, new StringSchema().example("1500.00"));
    }

    @Bean
    Jackson2ObjectMapperBuilderCustomizer moneyAsText() {
        return builder -> builder.serializers(new StdSerializer<>(BigDecimal.class) {
            @Override
            public void serialize(BigDecimal value, JsonGenerator json, SerializerProvider provider)
                    throws IOException {
                json.writeString(value.toPlainString());
            }
        });
    }
}
