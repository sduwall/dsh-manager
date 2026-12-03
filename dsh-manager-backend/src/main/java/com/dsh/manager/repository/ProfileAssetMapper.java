package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.ProfileAsset;
import org.apache.ibatis.annotations.Mapper;

/** 工作台 / 配方引用的插件与技能（{@code tbl_profile_asset}）。 */
@Mapper
public interface ProfileAssetMapper extends BaseMapper<ProfileAsset> {
}
