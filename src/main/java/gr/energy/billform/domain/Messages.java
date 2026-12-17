package gr.energy.billform.domain;

import java.util.Map;

/** Fills an English message template: each {name} is replaced by the parameter of that name. */
public final class Messages {

    private Messages() {
    }

    public static String fill(String template, Map<String, String> params) {
        String message = template;
        for (Map.Entry<String, String> param : params.entrySet()) {
            message = message.replace("{" + param.getKey() + "}", param.getValue());
        }
        return message;
    }
}
