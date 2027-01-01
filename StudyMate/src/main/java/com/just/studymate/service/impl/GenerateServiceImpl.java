package com.just.studymate.service.impl;

import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.just.studymate.client.AiClient;
import com.just.studymate.client.dto.AdviceData;
import com.just.studymate.client.dto.AdviceRequest;
import com.just.studymate.client.dto.AiOptions;
import com.just.studymate.client.dto.AiResult;
import com.just.studymate.client.dto.ExerciseData;
import com.just.studymate.client.dto.ExerciseRequest;
import com.just.studymate.client.dto.SummaryData;
import com.just.studymate.client.dto.SummaryRequest;
import com.just.studymate.constant.MessageConstant;
import com.just.studymate.context.BaseContext;
import com.just.studymate.exception.AiServiceException;
import com.just.studymate.exception.BaseException;
import com.just.studymate.exception.ParameterErrorException;
import com.just.studymate.mapper.ExerciseFeedbackMapper;
import com.just.studymate.mapper.DocMapper;
import com.just.studymate.mapper.GenerateRecordMapper;
import com.just.studymate.mapper.StudyRecordMapper;
import com.just.studymate.pojo.dto.AdviceDTO;
import com.just.studymate.pojo.dto.ExerciseDTO;
import com.just.studymate.pojo.dto.ExerciseFeedbackDTO;
import com.just.studymate.pojo.dto.SummaryDTO;
import com.just.studymate.pojo.entity.ExerciseFeedback;
import com.just.studymate.pojo.entity.Doc;
import com.just.studymate.pojo.entity.GenerateRecord;
import com.just.studymate.pojo.entity.ModelSetting;
import com.just.studymate.pojo.entity.StudyRecord;
import com.just.studymate.pojo.vo.AdviceResultVO;
import com.just.studymate.pojo.vo.ExerciseResultVO;
import com.just.studymate.pojo.vo.ExerciseVO;
import com.just.studymate.pojo.vo.GenerateRecordDetailVO;
import com.just.studymate.pojo.vo.GenerateRecordVO;
import com.just.studymate.pojo.vo.SummaryResultVO;
import com.just.studymate.result.PageResult;
import com.just.studymate.service.GenerateService;
import com.just.studymate.service.ModelSettingService;
import com.just.studymate.utils.JsonUtil;
import feign.FeignException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
public class GenerateServiceImpl implements GenerateService {

    @Autowired
    private AiClient aiClient;
    @Autowired
    private GenerateRecordMapper generateRecordMapper;
    @Autowired
    private ExerciseFeedbackMapper exerciseFeedbackMapper;
    @Autowired
    private StudyRecordMapper studyRecordMapper;
    @Autowired
    private ModelSettingService modelSettingService;
    @Autowired
    private DocMapper docMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ExerciseResultVO exercise(ExerciseDTO dto) {
        checkPoint(dto == null ? null : dto.getKnowledgePoint());
        int count = dto.getCount() == null ? 5 : dto.getCount();
        if (count < 1 || count > 10) {
            throw new ParameterErrorException(MessageConstant.PARAM_ERROR);
        }
        String difficulty = dto.getDifficulty() == null ? "medium" : dto.getDifficulty();
        String questionType = dto.getQuestionType() == null ? "mixed" : dto.getQuestionType();
        if (!List.of("easy", "medium", "hard").contains(difficulty) || !List.of("choice", "short_answer", "mixed").contains(questionType)) {
            throw new ParameterErrorException(MessageConstant.PARAM_ERROR);
        }

        ExerciseRequest request = new ExerciseRequest();
        request.setKnowledgePoint(dto.getKnowledgePoint());
        request.setCount(count);
        request.setDifficulty(difficulty);
        request.setQuestionType(questionType);
        List<Long> docIds = checkDocRefs(dto.getDocIds());
        request.setDocIds(docIds);
        applyModelConfig(request);

        AiResult<ExerciseData> resp = call(request, r -> aiClient.genExercise(r));
        List<ExerciseVO> exercises = resp.getData().getExercises();
        if (exercises == null || exercises.isEmpty()) {
            throw new AiServiceException(MessageConstant.GENERATE_FAILED);
        }

        GenerateRecord record = new GenerateRecord();
        record.setUserId(BaseContext.getCurrentId());
        record.setType("exercise");
        record.setKnowledgePoint(dto.getKnowledgePoint());
        record.setItemCount(exercises.size());
        record.setContent(JsonUtil.toJson(Map.of("exercises", exercises)));
        record.setTitle(dto.getKnowledgePoint());
        record.setCreateTime(LocalDateTime.now());
        generateRecordMapper.insert(record);
        saveStudyRecord("exercise", record.getId(), dto.getKnowledgePoint(), "生成了 " + exercises.size() + " 道练习题");

        ExerciseResultVO vo = new ExerciseResultVO();
        vo.setRecordId(record.getId());
        vo.setExercises(exercises);
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SummaryResultVO summary(SummaryDTO dto) {
        checkPoint(dto == null ? null : dto.getKnowledgePoint());

        SummaryRequest request = new SummaryRequest();
        request.setKnowledgePoint(dto.getKnowledgePoint());
        request.setDocIds(checkDocRefs(dto.getDocIds()));
        applyModelConfig(request);
        AiResult<SummaryData> resp = call(request, r -> aiClient.genSummary(r));
        SummaryData data = resp.getData();

        GenerateRecord record = new GenerateRecord();
        record.setUserId(BaseContext.getCurrentId());
        record.setType("summary");
        record.setKnowledgePoint(dto.getKnowledgePoint());
        record.setItemCount(1);
        record.setContent(JsonUtil.toJson(Map.of("summary", data.getSummary(), "keyPoints", data.getKeyPoints())));
        record.setTitle(dto.getKnowledgePoint());
        record.setCreateTime(LocalDateTime.now());
        generateRecordMapper.insert(record);
        saveStudyRecord("summary", record.getId(), dto.getKnowledgePoint(), truncate(data.getSummary(), 50));

        SummaryResultVO vo = new SummaryResultVO();
        vo.setRecordId(record.getId());
        vo.setSummary(data.getSummary());
        vo.setKeyPoints(data.getKeyPoints());
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdviceResultVO advice(AdviceDTO dto) {
        if (dto == null || dto.getWeakPoints() == null || dto.getWeakPoints().isEmpty() || dto.getWeakPoints().size() > 10) {
            throw new ParameterErrorException(MessageConstant.PARAM_ERROR);
        }
        for (String point : dto.getWeakPoints()) {
            if (!StringUtils.hasText(point) || point.length() > 50) {
                throw new ParameterErrorException(MessageConstant.PARAM_ERROR);
            }
        }

        AdviceRequest request = new AdviceRequest();
        request.setWeakPoints(dto.getWeakPoints());
        applyModelConfig(request);
        AiResult<AdviceData> resp = call(request, r -> aiClient.genAdvice(r));
        AdviceData data = resp.getData();

        GenerateRecord record = new GenerateRecord();
        record.setUserId(BaseContext.getCurrentId());
        record.setType("advice");
        record.setKnowledgePoint(truncate(String.join("、", dto.getWeakPoints()), 255));
        record.setItemCount(1);
        record.setContent(JsonUtil.toJson(Map.of("advice", data.getAdvice(), "plan", data.getPlan())));
        record.setTitle(truncate(String.join("、", dto.getWeakPoints()), 50));
        record.setCreateTime(LocalDateTime.now());
        generateRecordMapper.insert(record);
        saveStudyRecord("advice", record.getId(), record.getTitle(), truncate(data.getAdvice(), 50));

        AdviceResultVO vo = new AdviceResultVO();
        vo.setRecordId(record.getId());
        vo.setAdvice(data.getAdvice());
        vo.setPlan(data.getPlan());
        return vo;
    }

    @Override
    public PageResult<GenerateRecordVO> records(String type, Integer page, Integer pageSize) {
        if (StringUtils.hasText(type) && !List.of("exercise", "summary", "advice").contains(type)) {
            throw new ParameterErrorException(MessageConstant.PARAM_ERROR);
        }
        page = page == null || page < 1 ? 1 : page;
        pageSize = pageSize == null || pageSize < 1 ? 10 : (pageSize > 50 ? 50 : pageSize);
        PageHelper.startPage(page, pageSize);
        List<GenerateRecordVO> list = generateRecordMapper.selectPage(BaseContext.getCurrentId(), type);
        PageInfo<GenerateRecordVO> pageInfo = new PageInfo<>(list);
        return new PageResult<>(pageInfo.getTotal(), list);
    }

    @Override
    public GenerateRecordDetailVO recordDetail(Long recordId) {
        GenerateRecord record = generateRecordMapper.getById(recordId);
        if (record == null) {
            throw new BaseException(MessageConstant.RECORD_NOT_FOUND);
        }
        if (!record.getUserId().equals(BaseContext.getCurrentId())) {
            throw new BaseException(MessageConstant.NO_PERMISSION);
        }
        GenerateRecordDetailVO vo = new GenerateRecordDetailVO();
        vo.setRecordId(record.getId());
        vo.setType(record.getType());
        vo.setKnowledgePoint(record.getKnowledgePoint());
        vo.setContent(JsonUtil.parseMap(record.getContent()));
        vo.setCreateTime(record.getCreateTime());
        return vo;
    }

    @Override
    public void feedback(ExerciseFeedbackDTO dto) {
        if (dto == null || dto.getRecordId() == null || dto.getNo() == null || dto.getNo() < 1 || dto.getIsMastered() == null) {
            throw new ParameterErrorException(MessageConstant.PARAM_ERROR);
        }
        GenerateRecord record = generateRecordMapper.getById(dto.getRecordId());
        if (record == null) {
            throw new BaseException(MessageConstant.RECORD_NOT_FOUND);
        }
        if (!record.getUserId().equals(BaseContext.getCurrentId())) {
            throw new BaseException(MessageConstant.NO_PERMISSION);
        }
        if (!"exercise".equals(record.getType())) {
            throw new ParameterErrorException(MessageConstant.PARAM_ERROR);
        }
        Map<String, Object> content = JsonUtil.parseMap(record.getContent());
        Object exercises = content == null ? null : content.get("exercises");
        if (!(exercises instanceof List<?> items) || items.stream().noneMatch(item ->
                item instanceof Map<?, ?> exercise && exercise.get("no") instanceof Number no
                        && no.intValue() == dto.getNo())) {
            throw new ParameterErrorException(MessageConstant.PARAM_ERROR);
        }

        ExerciseFeedback feedback = new ExerciseFeedback();
        feedback.setRecordId(dto.getRecordId());
        feedback.setUserId(BaseContext.getCurrentId());
        feedback.setNo(dto.getNo());
        feedback.setIsMastered(dto.getIsMastered());
        feedback.setCreateTime(LocalDateTime.now());
        exerciseFeedbackMapper.upsert(feedback);
    }

    private <T, R> AiResult<R> call(T request, java.util.function.Function<T, AiResult<R>> invoker) {
        try {
            AiResult<R> resp = invoker.apply(request);
            if (resp == null || !resp.isSuccess() || resp.getData() == null) {
                throw new AiServiceException(resp == null || resp.getMsg() == null
                        ? MessageConstant.GENERATE_FAILED : resp.getMsg());
            }
            return resp;
        } catch (FeignException e) {
            log.error("调用 AI 生成服务失败：", e);
            throw new AiServiceException(MessageConstant.AI_SERVICE_BUSY);
        }
    }

    /** 校验“基于资料出题/总结”选择的资料归属，最多 5 篇；为空表示纯知识点生成。 */
    private List<Long> checkDocRefs(List<Long> docIds) {
        List<Long> result = new java.util.ArrayList<>();
        if (docIds == null || docIds.isEmpty()) return result;
        if (docIds.size() > 5) throw new ParameterErrorException(MessageConstant.PARAM_ERROR);
        Long userId = BaseContext.getCurrentId();
        for (Long docId : docIds) {
            if (docId == null) throw new ParameterErrorException(MessageConstant.PARAM_ERROR);
            Doc doc = docMapper.getById(docId);
            if (doc == null) throw new BaseException(MessageConstant.DOC_NOT_FOUND);
            if (!doc.getUserId().equals(userId)) throw new BaseException(MessageConstant.NO_PERMISSION);
            if (!"READY".equals(doc.getStatus())) throw new BaseException(MessageConstant.DOC_NOT_READY);
            if (!result.contains(docId)) result.add(docId);
        }
        return result;
    }

    /** 把用户在「设置」页配置的模型服务塞进请求；没配则留空，由 Python 用默认值。 */
    private void applyModelConfig(AiOptions request) {
        ModelSetting cfg = modelSettingService.resolve(BaseContext.getCurrentId(), null);
        request.setModel(cfg.getModel());
        request.setBaseUrl(cfg.getBaseUrl());
        request.setApiKey(cfg.getApiKey());
    }

    private void checkPoint(String knowledgePoint) {
        if (!StringUtils.hasText(knowledgePoint) || knowledgePoint.length() > 50) {
            throw new ParameterErrorException(MessageConstant.PARAM_ERROR);
        }
    }

    private void saveStudyRecord(String type, Long refId, String title, String brief) {
        StudyRecord record = new StudyRecord();
        record.setUserId(BaseContext.getCurrentId());
        record.setRecordType(type);
        record.setRefId(refId);
        record.setTitle(truncate(title, 50));
        record.setBrief(truncate(brief, 50));
        record.setCreateTime(LocalDateTime.now());
        studyRecordMapper.insert(record);
    }

    private String truncate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() > max ? text.substring(0, max) : text;
    }
}
