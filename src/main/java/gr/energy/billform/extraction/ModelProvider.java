package gr.energy.billform.extraction;

/**
 * The model vendors the app can call. Each one reads its API key from its own environment variable.
 */
public enum ModelProvider {

    ANTHROPIC("ANTHROPIC_API_KEY"),
    GEMINI("GEMINI_API_KEY");

    private final String apiKeyVariable;

    ModelProvider(String apiKeyVariable) {
        this.apiKeyVariable = apiKeyVariable;
    }

    /** The environment variable that holds this vendor's API key. */
    public String apiKeyVariable() {
        return apiKeyVariable;
    }
}
