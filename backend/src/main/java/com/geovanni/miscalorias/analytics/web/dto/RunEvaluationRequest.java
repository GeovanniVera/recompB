package com.geovanni.miscalorias.analytics.web.dto;

import java.time.LocalDate;

/** Optional end date of the evaluation window; the current day is used when omitted. */
public record RunEvaluationRequest(LocalDate evaluatedOn) {
}
