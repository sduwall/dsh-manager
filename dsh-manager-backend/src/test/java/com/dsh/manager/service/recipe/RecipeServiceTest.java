package com.dsh.manager.service.recipe;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.RecipeRequest;
import com.dsh.manager.domain.entity.Recipe;
import com.dsh.manager.domain.vo.RecipeVO;
import com.dsh.manager.repository.RecipeMapper;
import com.dsh.manager.service.auth.AccessGuard;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 配方广场服务单测：客户端只读上架、管理列表权限、bundles 序列化/解析、唯一码校验。
 */
@ExtendWith(MockitoExtension.class)
class RecipeServiceTest {

    @Mock
    private RecipeMapper recipeMapper;
    @Mock
    private AccessGuard accessGuard;
    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private RecipeService recipeService;

    @Test
    void listPublishedFiltersStatusAndSorts() {
        Recipe a = recipe("web-workbench", 1, 10);
        Recipe b = recipe("agent-team", 1, 20);
        when(recipeMapper.selectList(any(QueryWrapper.class))).thenReturn(Arrays.asList(a, b));

        List<RecipeVO> list = recipeService.listPublished();

        assertEquals(2, list.size());
        assertEquals("web-workbench", list.get(0).getRecipeCode());
        assertEquals(Arrays.asList("@scope/base@1.0.0", "@scope/web@1.0.0"), list.get(0).getBundles());
        // 客户端只读路径不需要管理权限
        verify(accessGuard, never()).requireConsole(anyString());
    }

    @Test
    void listAllRequiresConsolePermission() {
        when(recipeMapper.selectList(any(QueryWrapper.class))).thenReturn(Collections.emptyList());

        recipeService.listAll();

        verify(accessGuard).requireConsole("recipe:manage");
    }

    @Test
    void saveSerializesBundlesAndRequiresPermission() {
        RecipeRequest req = new RecipeRequest();
        req.setRecipeCode("new-recipe");
        req.setTitleZh("新配方");
        req.setTitleEn("New Recipe");
        req.setSuggestedProfile("wall-new");
        req.setBundles(Arrays.asList(" @scope/a@1.0.0 ", " ", "@scope/b@2.0.0"));
        when(recipeMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);
        when(recipeMapper.insert(any(Recipe.class))).thenReturn(1);
        when(recipeMapper.selectById(any())).thenAnswer(inv -> {
            Recipe saved = inv.getArgument(0);
            return saved != null ? saved : recipe("new-recipe", 1, 0);
        });

        recipeService.save(req);

        ArgumentCaptor<Recipe> captor = ArgumentCaptor.forClass(Recipe.class);
        verify(recipeMapper).insert(captor.capture());
        Recipe inserted = captor.getValue();
        assertEquals("[\"@scope/a@1.0.0\",\"@scope/b@2.0.0\"]", inserted.getBundlesJson());
        verify(accessGuard).requireConsole("recipe:manage");
    }

    @Test
    void saveRejectsDuplicateCode() {
        RecipeRequest req = new RecipeRequest();
        req.setRecipeCode("dup");
        req.setTitleZh("重复");
        req.setTitleEn("Dup");
        req.setSuggestedProfile("wall-dup");
        when(recipeMapper.selectCount(any(QueryWrapper.class))).thenReturn(1L);

        assertThrows(com.dsh.manager.exception.BizException.class, () -> recipeService.save(req));
        verify(recipeMapper, never()).insert(any(Recipe.class));
    }

    @Test
    void parseBundlesToleratesBrokenJson() {
        RecipeVO vo = RecipeVO.from(recipe("bad", 1, 0));
        // 正常 JSON 能解析
        assertEquals(Arrays.asList("@scope/base@1.0.0", "@scope/web@1.0.0"), vo.getBundles());

        Recipe bad = recipe("bad", 1, 0);
        bad.setBundlesJson("not-json");
        assertTrue(RecipeVO.from(bad).getBundles().isEmpty());
    }

    private Recipe recipe(String code, int status, int sortOrder) {
        Recipe r = new Recipe();
        r.setId(1L);
        r.setRecipeCode(code);
        r.setTitleZh("标题 " + code);
        r.setTitleEn("Title " + code);
        r.setDescZh("描述");
        r.setDescEn("Desc");
        r.setSuggestedProfile("wall-" + code);
        r.setBundlesJson("[\"@scope/base@1.0.0\",\"@scope/web@1.0.0\"]");
        r.setStatus(status);
        r.setSortOrder(sortOrder);
        r.setCreateTime(LocalDateTime.now());
        r.setUpdateTime(LocalDateTime.now());
        return r;
    }
}
