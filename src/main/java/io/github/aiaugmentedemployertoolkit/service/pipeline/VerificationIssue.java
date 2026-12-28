package io.github.aiaugmentedemployertoolkit.service.pipeline;

/**
 * 一条可回喂给模型的校验问题。
 * <p>
 * 用类型而不是纯字符串，是为了让修复策略能按问题类型给出不同提示：
 * 解析失败只要求 JSON，字段缺失重申 schema，比例不一致要求重算。
 */
public record VerificationIssue(Type type, String message) {

    public enum Type {
        PARSE_FAILURE,
        MISSING_FIELD,
        INVALID_VALUE,
        RATIO_MISMATCH,
        REPAIR_FAILED
    }
}
