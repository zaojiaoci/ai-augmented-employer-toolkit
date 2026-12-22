package io.github.aiaugmentedemployertoolkit.dto;

/**
 * 分析结果状态。
 * <p>
 * 由服务端在解析与校验后注入，模型不产出此字段。
 * 它把「模型输出是否可信」从隐含的约定变成显式状态：
 * <ul>
 *   <li>{@link #OK} — 首次输出即通过校验；</li>
 *   <li>{@link #REPAIRED} — 首次输出未通过，修复重试后通过；</li>
 *   <li>{@link #INSUFFICIENT_EVIDENCE} — 修复后仍未通过，拒绝给出比例，而不是编一个数字。</li>
 * </ul>
 */
public enum AnalysisStatus {
    OK,
    REPAIRED,
    INSUFFICIENT_EVIDENCE
}
