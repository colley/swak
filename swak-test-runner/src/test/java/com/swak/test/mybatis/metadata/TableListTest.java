package com.swak.test.mybatis.metadata;

import com.swak.common.exception.ArgumentException;
import com.swak.jdbc.metadata.TableList;
import com.swak.test.mybatis.fixture.DeptEntity;
import com.swak.test.mybatis.fixture.UserEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link TableList} 是「表别名树」：主表为根，join 出来的表按 pIndex 挂到父节点下。
 * 所有前缀解析（{@code getPrefix*}）都在这棵树上找节点，找不到就回落到根别名或父表。
 * <p>这里直接造树验证每条分支，包括无别名时「别名 + 序号」的兜底命名。</p>
 */
@DisplayName("表别名树")
class TableListTest {

    private TableList table;

    /**
     * 构造的树（index 即节点序号）：
     * <pre>
     *  1 t_user      别名 t   (根)
     *  ├─ 3 t_user   别名 d   (与根同类，用于 dg 向上找同类祖先)
     *  │   └─ 5 t_dept 别名 x
     *  2 t_dept      别名 d   无别名 → 前缀 "d2"
     *  └─ 4 t_dept   别名 d2
     * </pre>
     */
    @BeforeEach
    void setUp() {
        table = new TableList();
        table.setRootClass(UserEntity.class);
        table.setAlias("t");
        table.put(null, UserEntity.class, true, "t", 1);
        table.put(null, DeptEntity.class, false, "d", 2);
        table.put(1, UserEntity.class, false, "d", 3);
        table.put(2, DeptEntity.class, true, "d2", 4);
        table.put(3, DeptEntity.class, true, "x", 5);
    }

    @Nested
    @DisplayName("put：挂载节点")
    class Put {

        @Test
        @DisplayName("pIndex 为空挂到一级，否则挂到对应节点的子集")
        void putByIndex() {
            assertThat(table.getChild()).hasSize(2);
            assertThat(table.getAll()).hasSize(5);
            assertThat(table.getChild().get(0).getClazz()).isEqualTo(UserEntity.class);

            TableList.Node root = table.getChild().get(0);
            assertThat(root.getList()).hasSize(1);
            assertThat(root.getList().get(0).getIndex()).isEqualTo(3);
            // 兄弟节点下各挂各的
            assertThat(table.getChild().get(1).getList().get(0).getIndex()).isEqualTo(4);
        }

        @Test
        @DisplayName("getByClassFirst 取同类第一个节点")
        void lookup() {
            assertThat(table.getByClassFirst(DeptEntity.class).getIndex()).isEqualTo(2);
            assertThat(table.getByClassFirst(String.class)).isNull();
        }
    }

    @Nested
    @DisplayName("getPrefix：按序号/类型取前缀")
    class GetPrefix {

        @Test
        @DisplayName("index 为空：主类直接给根别名，其余按同类第一个节点")
        void withoutIndex() {
            // 主类且非 label，直接短切到根别名
            assertThat(table.getPrefix(null, UserEntity.class, false)).isEqualTo("t");
            // isLabel 跳过快路径，走节点查找，结果仍是根别名（节点带别名）
            assertThat(table.getPrefix(null, UserEntity.class, true)).isEqualTo("t");
            // 无别名节点用「别名 + 序号」
            assertThat(table.getPrefix(null, DeptEntity.class, false)).isEqualTo("d2");
            // 找不到节点且没有父表，回落到根别名
            assertThat(table.getPrefix(null, String.class, false)).isEqualTo("t");
        }

        @Test
        @DisplayName("index 命中且类型一致：按节点自身别名规则")
        void indexMatched() {
            assertThat(table.getPrefix(2, DeptEntity.class, false)).isEqualTo("d2");
            assertThat(table.getPrefix(4, DeptEntity.class, false)).isEqualTo("d2");
            assertThat(table.getPrefix(3, UserEntity.class, false)).isEqualTo("d3");
        }

        @Test
        @DisplayName("index 命中但类型不符：先向上找同类祖先，再退到同类末节点，最后回落根别名")
        void indexMismatched() {
            // 5 是 t_dept，向上找 t_user 的祖先 → 节点 3（无别名）→ d3
            assertThat(table.getPrefix(5, UserEntity.class, false)).isEqualTo("d3");
            // 3 是 t_user，向上没有 t_dept 祖先，主类是 t_user 所以不走「同类末节点」分支
            assertThat(table.getPrefix(3, DeptEntity.class, false)).isEqualTo("x");
            // 2 是 t_dept，向上没有 t_user 祖先，主类就是 t_user → 根别名
            assertThat(table.getPrefix(2, UserEntity.class, false)).isEqualTo("t");
        }
    }

    @Nested
    @DisplayName("getPrefixOther：ON 条件里取「对方表」前缀")
    class GetPrefixOther {

        @Test
        @DisplayName("index 为空：同类节点优先，其次父表，最后根别名")
        void withoutIndex() {
            assertThat(table.getPrefixOther(null, UserEntity.class)).isEqualTo("t");
            assertThat(table.getPrefixOther(null, String.class)).isEqualTo("t");
        }

        @Test
        @DisplayName("index 命中：祖先有同类时用祖先，否则按根类/同类节点数分流")
        void withIndex() {
            // 4 的父节点 2 就是 t_dept → 用节点 2 的「别名 + 序号」
            assertThat(table.getPrefixOther(4, DeptEntity.class)).isEqualTo("d2");
            // 5 向上找不到 t_dept 祖先；同类节点 3 个，取第一个不同序号的（节点 2）
            assertThat(table.getPrefixOther(5, DeptEntity.class)).isEqualTo("d2");
            // 1 本身就是主类 → 根别名
            assertThat(table.getPrefixOther(1, UserEntity.class)).isEqualTo("t");
            // 找不到该类节点 → 根别名
            assertThat(table.getPrefixOther(1, String.class)).isEqualTo("t");
        }

        @Test
        @DisplayName("同类只有一个节点时回落到根别名")
        void singleNodeFallsBackToRootAlias() {
            TableList single = new TableList();
            single.setRootClass(UserEntity.class);
            single.setAlias("t");
            single.put(null, UserEntity.class, true, "t", 1);
            single.put(1, DeptEntity.class, true, "d", 2);

            assertThat(single.getPrefixOther(2, DeptEntity.class)).isEqualTo("t");
        }
    }

    @Nested
    @DisplayName("getPrefixByClass / Assert / Parent")
    class ByClass {

        @Test
        @DisplayName("按类型取前缀，找不到时回落到父表或根别名")
        void byClass() {
            assertThat(table.getPrefixByClass(UserEntity.class)).isEqualTo("t");
            assertThat(table.getPrefixByClass(DeptEntity.class)).isEqualTo("d2");
            assertThat(table.getPrefixByClass(String.class)).isEqualTo("t");

            TableList child = childOf(table);
            assertThat(child.getPrefixByClass(UserEntity.class)).isEqualTo("t");
        }

        @Test
        @DisplayName("Assert 版本找不到类型时直接报错")
        void byClassAssert() {
            assertThat(table.getPrefixByClassAssert(UserEntity.class)).isEqualTo("t");
            assertThat(table.getPrefixByClassAssert(DeptEntity.class)).isEqualTo("d2");
            assertThatThrownBy(() -> table.getPrefixByClassAssert(String.class))
                    .isInstanceOf(ArgumentException.class)
                    .hasMessageContaining("String");
        }

        @Test
        @DisplayName("Parent 版本沿父链向上找，直到根别名")
        void byClassParent() {
            assertThat(table.getPrefixByClassParent(UserEntity.class)).isEqualTo("t");
            assertThat(table.getPrefixByClassParent(DeptEntity.class)).isEqualTo("d2");

            TableList child = childOf(table);
            assertThat(child.getPrefixByClassParent(UserEntity.class)).isEqualTo("t");

            TableList orphan = new TableList();
            orphan.setRootClass(UserEntity.class);
            orphan.setAlias("x");
            assertThat(orphan.getPrefixByClassParent(DeptEntity.class)).isEqualTo("x");
        }
    }

    @Nested
    @DisplayName("根节点自己的类没有节点时")
    class RootWithoutNode {

        @Test
        @DisplayName("主类没有节点也直接给根别名，其余类型同样回落")
        void bareTable() {
            TableList bare = new TableList();
            bare.setRootClass(UserEntity.class);
            bare.setAlias("x");

            assertThat(bare.getPrefixByClass(UserEntity.class)).isEqualTo("x");
            assertThat(bare.getPrefixByClass(DeptEntity.class)).isEqualTo("x");
            assertThat(bare.getPrefixByClassParent(UserEntity.class)).isEqualTo("x");
            assertThat(bare.getPrefixByClassParent(DeptEntity.class)).isEqualTo("x");
            assertThat(bare.getPrefixByClassAssert(UserEntity.class)).isEqualTo("x");
        }

        @Test
        @DisplayName("同类第一个节点带别名时直接用别名")
        void aliasedFirstNode() {
            TableList aliased = new TableList();
            aliased.setRootClass(UserEntity.class);
            aliased.setAlias("t");
            aliased.put(null, UserEntity.class, true, "t", 1);
            aliased.put(null, DeptEntity.class, true, "d", 2);

            assertThat(aliased.getPrefixByClass(DeptEntity.class)).isEqualTo("d");
            assertThat(aliased.getPrefixByClassParent(DeptEntity.class)).isEqualTo("d");
            assertThat(aliased.getPrefixByClassAssert(DeptEntity.class)).isEqualTo("d");
        }
    }

    @Nested
    @DisplayName("挂在父表下的子表列表")
    class ParentFallback {

        private TableList child;

        @BeforeEach
        void setUp() {
            TableList parent = new TableList();
            parent.setRootClass(UserEntity.class);
            parent.setAlias("t");
            parent.put(null, UserEntity.class, true, "t", 1);

            child = new TableList();
            child.setParent(parent);
            child.setRootClass(DeptEntity.class);
            child.setAlias("d");
            child.put(null, UserEntity.class, true, "c", 1);
        }

        @Test
        @DisplayName("本表找不到对应类型时沿父链取前缀")
        void fallbackToParent() {
            assertThat(child.getPrefix(null, UserEntity.class, false)).isEqualTo("c");
            assertThat(child.getPrefix(null, String.class, false)).isEqualTo("t");

            assertThat(child.getPrefixOther(null, UserEntity.class)).isEqualTo("c");
            assertThat(child.getPrefixOther(null, String.class)).isEqualTo("t");
            // 同类只有一个节点 → 交回父表
            assertThat(child.getPrefixOther(1, UserEntity.class)).isEqualTo("t");
        }

        @Test
        @DisplayName("同类节点阈值：0 个、1 个、多个但序号全相同都回落")
        void nodeCountBranches() {
            TableList dup = new TableList();
            dup.setRootClass(UserEntity.class);
            dup.setAlias("t");
            dup.put(null, UserEntity.class, true, "t", 1);
            dup.put(null, DeptEntity.class, true, "d", 2);
            dup.put(null, DeptEntity.class, false, "d", 2);

            // 两个节点序号相同，遍历找不到「不同序号」的兄弟 → 回落根别名
            assertThat(dup.getPrefixOther(2, DeptEntity.class)).isEqualTo("t");
        }
    }

    @Test
    @DisplayName("contain 判断类型是否已入表，clear 清空节点")
    void containAndClear() {
        assertThat(table.contain(null)).isFalse();
        assertThat(table.contain(UserEntity.class)).isTrue();
        assertThat(table.contain(DeptEntity.class)).isTrue();
        assertThat(table.contain(String.class)).isFalse();

        table.clear();
        assertThat(table.getAll()).isEmpty();
        assertThat(table.getChild()).isEmpty();
        // 根类型不清，仍算命中
        assertThat(table.contain(UserEntity.class)).isTrue();
        assertThat(table.contain(DeptEntity.class)).isFalse();
    }

    private static TableList childOf(TableList parent) {
        TableList child = new TableList();
        child.setParent(parent);
        child.setRootClass(DeptEntity.class);
        child.setAlias("d");
        return child;
    }
}
