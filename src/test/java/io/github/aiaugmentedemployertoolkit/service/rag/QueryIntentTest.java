package io.github.aiaugmentedemployertoolkit.service.rag;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QueryIntentTest {

    @Test
    void detectsDecisionQueries() {
        assertTrue(QueryIntent.isDecisionQuery("这个岗位的替代率是多少？"));
        assertTrue(QueryIntent.isDecisionQuery("我会不会被 AI 替代"));
        assertTrue(QueryIntent.isDecisionQuery("转岗之后薪资怎么样"));
        assertTrue(QueryIntent.isDecisionQuery("要不要考虑换工作"));
    }

    @Test
    void leavesDescriptiveQueriesAlone() {
        assertFalse(QueryIntent.isDecisionQuery("请总结这份岗位职责"));
        assertFalse(QueryIntent.isDecisionQuery("分析一下日常工作流程"));
        assertFalse(QueryIntent.isDecisionQuery(null));
        assertFalse(QueryIntent.isDecisionQuery("  "));
    }
}
