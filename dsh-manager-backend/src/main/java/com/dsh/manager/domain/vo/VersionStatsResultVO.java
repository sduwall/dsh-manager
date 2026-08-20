package com.dsh.manager.domain.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 版本分布统计结果 VO（契约 6.3：data.list）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class VersionStatsResultVO {

    private List<VersionStatVO> list;
}
