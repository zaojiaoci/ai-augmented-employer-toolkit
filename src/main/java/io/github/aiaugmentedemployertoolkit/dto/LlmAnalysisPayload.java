package io.github.aiaugmentedemployertoolkit.dto;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 模型输出的结构化载荷，只包含模型应该产出的字段。
 * <p>
 * 它只服务于 {@code BeanOutputConverter} 的 JSON schema 与反序列化；
 * 服务端注入的 {@code dataGuard}、{@code status} 不属于这里，放在 {@link AnalyzeResponse}。
 * 这样模型 schema 不会再混入服务端字段，也不需要靠 Jackson access 注解做排除。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LlmAnalysisPayload {

    @JsonPropertyDescription("自动化替代比率，0.0到1.0之间的数值，由任务拆解推导得出，表示「可自动化任务」占全部任务的比重；0表示几乎无任务可自动化，1表示几乎全部任务可自动化")
    private Double automationRatio;

    @JsonPropertyDescription("用一句话概括该岗位的任务结构，必须体现「增强而非替代」的主旨。禁止出现「你已被AI替代」「公司要裁员」等表述，应强调AI是放大人的工具")
    private String summary;

    @JsonPropertyDescription("任务拆解，按「可自动化」「可增强」「必须人做」三类列出具体任务，每类至少1项。可增强任务应占主导，体现人机协作")
    private TaskBreakdown taskBreakdown;

    @JsonPropertyDescription("说明比率是怎么算出来的，例如「12项任务中4项可自动化」，必须在正文中同步展示这个推导依据，不得只给一个数字")
    private String ratioBasis;

    @JsonPropertyDescription("对该比率的防误读说明，必须明确指出这是「任务占比」而非「人员缩减比例」，且强调可增强任务才是主要机会")
    private String ratioDisclaimer;

    @JsonPropertyDescription("转岗路径建议，包含可迁移技能、目标岗位、技能差距和鼓励语")
    private TransitionPath transitionPath;
}
