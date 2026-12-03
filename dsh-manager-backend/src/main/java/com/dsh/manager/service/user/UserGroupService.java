package com.dsh.manager.service.user;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.UserGroupSaveRequest;
import com.dsh.manager.domain.entity.UserGroup;
import com.dsh.manager.domain.entity.UserGroupMember;
import com.dsh.manager.domain.vo.UserGroupVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.repository.UserGroupMapper;
import com.dsh.manager.repository.UserGroupMemberMapper;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.Permission;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 人员分组：只做「批量操作的选取单位」，不参与鉴权。
 *
 * <p>查看分组与成员需 {@code user:list}（与用户列表同一权限），
 * 维护分组与成员需 {@code user:update:any}——分组能决定「批量停用谁」，
 * 这个动作的破坏力与单人停用同级，不能放开给只读用户。
 */
@Service
@RequiredArgsConstructor
public class UserGroupService {

    private final UserGroupMapper groupMapper;
    private final UserGroupMemberMapper memberMapper;
    private final AccessGuard accessGuard;

    public List<UserGroupVO> list() {
        accessGuard.requireConsole(Permission.USER_LIST);
        List<UserGroup> groups = groupMapper.selectList(new QueryWrapper<UserGroup>()
                .orderByAsc("sort_order")
                .orderByAsc("id"));
        Map<Long, Long> counts = new HashMap<>();
        for (Map<String, Object> row : memberMapper.countByGroup()) {
            Object gid = row.get("groupId");
            Object cnt = row.get("cnt");
            if (gid instanceof Number g && cnt instanceof Number c) {
                counts.put(g.longValue(), c.longValue());
            }
        }
        List<UserGroupVO> out = new ArrayList<>(groups.size());
        for (UserGroup g : groups) {
            UserGroupVO vo = toVO(g);
            vo.setMemberCount(counts.getOrDefault(g.getId(), 0L));
            out.add(vo);
        }
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public UserGroupVO create(UserGroupSaveRequest req) {
        accessGuard.requireConsole(Permission.USER_UPDATE_ANY);
        String code = req.getGroupCode().trim();
        ensureCodeUnique(code, null);
        UserGroup entity = new UserGroup();
        entity.setGroupCode(code);
        entity.setGroupName(req.getGroupName().trim());
        entity.setDescription(req.getDescription() == null ? "" : req.getDescription().trim());
        entity.setSortOrder(req.getSortOrder() == null ? 100 : req.getSortOrder());
        entity.setCreateTime(LocalDateTime.now());
        entity.setUpdateTime(LocalDateTime.now());
        groupMapper.insert(entity);
        UserGroupVO vo = toVO(entity);
        vo.setMemberCount(0L);
        return vo;
    }

    @Transactional(rollbackFor = Exception.class)
    public UserGroupVO update(Long id, UserGroupSaveRequest req) {
        accessGuard.requireConsole(Permission.USER_UPDATE_ANY);
        UserGroup existing = requireGroup(id);
        String code = req.getGroupCode().trim();
        ensureCodeUnique(code, id);
        existing.setGroupCode(code);
        existing.setGroupName(req.getGroupName().trim());
        existing.setDescription(req.getDescription() == null ? "" : req.getDescription().trim());
        if (req.getSortOrder() != null) {
            existing.setSortOrder(req.getSortOrder());
        }
        existing.setUpdateTime(LocalDateTime.now());
        groupMapper.updateById(existing);
        UserGroupVO vo = toVO(existing);
        vo.setMemberCount((long) memberMapper.listSubs(id).size());
        return vo;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        accessGuard.requireConsole(Permission.USER_UPDATE_ANY);
        requireGroup(id);
        memberMapper.deleteByGroup(id);
        groupMapper.deleteById(id);
    }

    public List<String> members(Long id) {
        accessGuard.requireConsole(Permission.USER_LIST);
        requireGroup(id);
        return memberMapper.listSubs(id);
    }

    /** 整体覆盖成员：先清空再插入，去重后落库。 */
    @Transactional(rollbackFor = Exception.class)
    public int setMembers(Long id, List<String> subs) {
        accessGuard.requireConsole(Permission.USER_UPDATE_ANY);
        requireGroup(id);
        memberMapper.deleteByGroup(id);
        if (subs == null || subs.isEmpty()) {
            return 0;
        }
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String sub : subs) {
            if (sub != null && !sub.isBlank()) {
                unique.add(sub.trim());
            }
        }
        for (String sub : unique) {
            memberMapper.insert(new UserGroupMember(id, sub));
        }
        return unique.size();
    }

    private UserGroup requireGroup(Long id) {
        UserGroup group = id == null ? null : groupMapper.selectById(id);
        if (group == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "分组不存在: id=" + id);
        }
        return group;
    }

    private void ensureCodeUnique(String code, Long excludeId) {
        QueryWrapper<UserGroup> qw = new QueryWrapper<UserGroup>().eq("group_code", code);
        if (excludeId != null) {
            qw.ne("id", excludeId);
        }
        Long count = groupMapper.selectCount(qw);
        if (count != null && count > 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "分组编码已存在: " + code);
        }
    }

    private UserGroupVO toVO(UserGroup g) {
        UserGroupVO vo = new UserGroupVO();
        vo.setId(g.getId());
        vo.setGroupCode(g.getGroupCode());
        vo.setGroupName(g.getGroupName());
        vo.setDescription(g.getDescription());
        vo.setSortOrder(g.getSortOrder());
        vo.setCreateTime(g.getCreateTime());
        return vo;
    }
}
