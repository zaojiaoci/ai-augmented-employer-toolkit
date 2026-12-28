package io.github.aiaugmentedemployertoolkit.service.rag;

import java.util.List;
import java.util.Locale;

/**
 * 判断用户问题是否属于「会影响决策」的查询。
 * <p>
 * 这类查询不允许把知识库里标记为 {@code illustrative} 的示意数据当作依据，
 * 因此在检索阶段直接排除；描述性/总结性问题仍保留示意数据，但会带可信度标签。
 */
public final class QueryIntent {

    private static final List<String> DECISION_KEYWORDS = List.of(
            "替代率", "被替代", "取代", "裁员", "失业", "转岗",
            "薪资", "工资", "收入", "值得", "要不要", "应该",
            "风险", "比例", "多少", "会不会", "前景", "选择");

    private QueryIntent() {
    }

    public static boolean isDecisionQuery(String query) {
        if (query == null || query.isBlank()) {
            return false;
        }
        String normalized = query.toLowerCase(Locale.ROOT);
        return DECISION_KEYWORDS.stream().anyMatch(normalized::contains);
    }
}
