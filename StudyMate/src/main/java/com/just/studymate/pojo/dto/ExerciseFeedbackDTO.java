package com.just.studymate.pojo.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.just.studymate.json.FeedbackBooleanDeserializer;
import lombok.Data;

import java.io.Serializable;

@Data
public class ExerciseFeedbackDTO implements Serializable {

    private Long recordId;
    private Integer no;
    @JsonDeserialize(using = FeedbackBooleanDeserializer.class)
    private Boolean isMastered;
}
