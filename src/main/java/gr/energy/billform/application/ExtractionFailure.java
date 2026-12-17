package gr.energy.billform.application;

/** What kind of failure kept the model from reading a bill, as the user needs to know it. */
public enum ExtractionFailure {
    /** No key on this server: the user fills in the form by hand. */
    NOT_SET_UP,
    /** The provider's daily quota is used up: try again tomorrow. */
    QUOTA_USED_UP,
    /** The service could not be reached, answered with an error, or the call was cut short. */
    UNAVAILABLE,
    /** The model answered, but not with something the app can use. */
    ANSWER_UNUSABLE,
    /** The model declined to read the document. */
    DECLINED
}
