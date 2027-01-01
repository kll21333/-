package com.just.studymate.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.just.studymate.client.AiClient;
import com.just.studymate.client.dto.AdviceData;
import com.just.studymate.client.dto.AdviceRequest;
import com.just.studymate.client.dto.AiResult;
import com.just.studymate.context.BaseContext;
import com.just.studymate.exception.AiServiceException;
import com.just.studymate.exception.BaseException;
import com.just.studymate.exception.ParameterErrorException;
import com.just.studymate.mapper.ExerciseFeedbackMapper;
import com.just.studymate.mapper.GenerateRecordMapper;
import com.just.studymate.mapper.StudyRecordMapper;
import com.just.studymate.pojo.dto.AdviceDTO;
import com.just.studymate.pojo.dto.ExerciseFeedbackDTO;
import com.just.studymate.pojo.dto.SummaryDTO;
import com.just.studymate.pojo.entity.GenerateRecord;
import com.just.studymate.pojo.entity.ModelSetting;
import com.just.studymate.service.ModelSettingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GenerateServiceImplTests {

    @Mock private AiClient aiClient;
    @Mock private GenerateRecordMapper generateRecordMapper;
    @Mock private ExerciseFeedbackMapper exerciseFeedbackMapper;
    @Mock private StudyRecordMapper studyRecordMapper;
    @Mock private ModelSettingService modelSettingService;
    @InjectMocks private GenerateServiceImpl service;

    @BeforeEach
    void setUser() {
        BaseContext.setCurrentId(10L);
    }

    @AfterEach
    void clearUser() {
        BaseContext.removeCurrentId();
    }

    private GenerateRecord exerciseRecord(String content) {
        GenerateRecord record = new GenerateRecord();
        record.setId(1L);
        record.setUserId(10L);
        record.setType("exercise");
        record.setContent(content);
        return record;
    }

    private ExerciseFeedbackDTO feedback(int no) {
        ExerciseFeedbackDTO dto = new ExerciseFeedbackDTO();
        dto.setRecordId(1L);
        dto.setNo(no);
        dto.setIsMastered(true);
        return dto;
    }

    @Test
    void acceptsExistingQuestionNumberEvenWhenNotSequential() {
        when(generateRecordMapper.getById(1L)).thenReturn(exerciseRecord("{\"exercises\":[{\"no\":7}]}"));
        service.feedback(feedback(7));
        verify(exerciseFeedbackMapper).upsert(argThat(value -> value.getNo() == 7 && value.getUserId() == 10L));
    }

    @Test
    void rejectsQuestionNumberAbsentFromSavedContent() {
        when(generateRecordMapper.getById(1L)).thenReturn(exerciseRecord("{\"exercises\":[{\"no\":1}]}"));
        assertThrows(ParameterErrorException.class, () -> service.feedback(feedback(999)));
        verifyNoInteractions(exerciseFeedbackMapper);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"exercises\":null}", "{\"exercises\":[]}", "broken json", "{\"exercises\":[null,{\"question\":\"old data\"}]}"})
    void rejectsFeedbackWhenSavedQuestionsCannotBeVerified(String content) {
        when(generateRecordMapper.getById(1L)).thenReturn(exerciseRecord(content));
        assertThrows(ParameterErrorException.class, () -> service.feedback(feedback(1)));
        verifyNoInteractions(exerciseFeedbackMapper);
    }

    @Test
    void retainsOwnershipCheckBeforeInspectingQuestions() {
        GenerateRecord record = exerciseRecord("{}");
        record.setUserId(20L);
        when(generateRecordMapper.getById(1L)).thenReturn(record);
        assertThrows(BaseException.class, () -> service.feedback(feedback(1)));
        verifyNoInteractions(exerciseFeedbackMapper);
    }

    @ParameterizedTest
    @ValueSource(strings = {"true", "false", "0", "1", "\"true\"", "\"false\""})
    void acceptsExistingBooleanAndZeroOneInputs(String value) throws Exception {
        ExerciseFeedbackDTO dto = new ObjectMapper().readValue("{\"isMastered\":" + value + "}", ExerciseFeedbackDTO.class);
        assertNotNull(dto.getIsMastered());
        assertEquals(List.of("true", "1", "\"true\"").contains(value), dto.getIsMastered());
    }

    @ParameterizedTest
    @ValueSource(strings = {"2", "-1", "0.5", "999999999999999999999999", "[]", "{}"})
    void rejectsUnsupportedMasteryValues(String value) {
        assertThrows(Exception.class, () -> new ObjectMapper().readValue("{\"isMastered\":" + value + "}", ExerciseFeedbackDTO.class));
    }

    @Test
    void acceptsMaximumAdviceInputWithoutExceedingDatabaseColumn() {
        AdviceDTO dto = new AdviceDTO();
        dto.setWeakPoints(Collections.nCopies(10, "递".repeat(50)));
        AdviceData data = new AdviceData();
        data.setAdvice("按阶段复习递归。");
        data.setPlan(List.of());
        AiResult<AdviceData> response = new AiResult<>();
        response.setCode(1);
        response.setData(data);
        when(modelSettingService.resolve(10L, null)).thenReturn(new ModelSetting());
        when(aiClient.genAdvice(any())).thenReturn(response);
        service.advice(dto);
        ArgumentCaptor<GenerateRecord> records = ArgumentCaptor.forClass(GenerateRecord.class);
        verify(generateRecordMapper).insert(records.capture());
        assertEquals(255, records.getValue().getKnowledgePoint().length());
        verify(aiClient).genAdvice(argThat((AdviceRequest request) -> request.getWeakPoints().equals(dto.getWeakPoints())));
        verify(studyRecordMapper).insert(any());
    }

    @Test
    void convertsEmptyAiResponseIntoBusinessError() {
        SummaryDTO dto = new SummaryDTO();
        dto.setKnowledgePoint("递归");
        when(modelSettingService.resolve(10L, null)).thenReturn(new ModelSetting());
        assertThrows(AiServiceException.class, () -> service.summary(dto));
        verifyNoInteractions(generateRecordMapper, studyRecordMapper);
    }
}
