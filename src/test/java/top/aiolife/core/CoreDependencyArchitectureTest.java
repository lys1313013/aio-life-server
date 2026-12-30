package top.aiolife.core;

import cn.dev33.satoken.stp.StpUtil;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.AioLifeMain;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideOutsideOfPackages;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 通用基础设施不能依赖业务模块的实体、Mapper 或服务。 */
class CoreDependencyArchitectureTest {
    // 只导入应用的编译输出。源码检查仍能覆盖已被 javac 内联的常量导入。
    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .importUrl(AioLifeMain.class.getProtectionDomain().getCodeSource().getLocation());

    @Test
    void 公共基础设施的类型和调用不引用业务模块() {
        noClasses()
                .that()
                .resideInAPackage("top.aiolife.core..")
                .should()
                .dependOnClassesThat(resideInAPackage("top.aiolife..")
                        .and(resideOutsideOfPackages("top.aiolife.core..", "top.aiolife.config..")))
                .check(PRODUCTION);
    }

    @Test
    void 所有控制器都必须通过参数注入或Guard获取身份() {
        noClasses()
                .that()
                .areMetaAnnotatedWith(RestController.class)
                .should()
                .dependOnClassesThat()
                .haveFullyQualifiedName(StpUtil.class.getName())
                .check(PRODUCTION);
    }

    @Test
    void 原生Wrapper片段只能由持久层拼装() {
        var rawSqlMethods = Set.of("last", "apply", "setSql");
        var violations = PRODUCTION.stream()
                .filter(resideOutsideOfPackages("..mapper..", "top.aiolife.core.mybatis.."))
                .flatMap(type -> type.getMethodCallsFromSelf().stream())
                .filter(call -> call.getTargetOwner().getPackageName().startsWith("com.baomidou.mybatisplus."))
                .filter(call -> rawSqlMethods.contains(call.getTarget().getName()))
                .map(call -> call.getDescription())
                .sorted()
                .toList();
        assertTrue(violations.isEmpty(), () -> String.join("\n", violations));
    }

    private static final Pattern PROJECT_IMPORT =
            Pattern.compile("(?m)^import\\s+(?:static\\s+)?top\\.aiolife\\.([a-zA-Z0-9_]+)\\.");
    private static final Set<String> INFRASTRUCTURE_MODULES = Set.of("core", "config");

    @Test
    void 公共基础设施不反向依赖业务模块() throws Exception {
        var violations = new ArrayList<String>();
        try (var paths = Files.walk(Path.of("src/main/java/top/aiolife/core"))) {
            var files = paths.filter(path -> path.toString().endsWith(".java")).toList();
            assertFalse(files.isEmpty(), "必须扫描实际公共基础设施源码");
            for (var file : files) {
                var imports = PROJECT_IMPORT.matcher(Files.readString(file));
                while (imports.find()) {
                    if (!INFRASTRUCTURE_MODULES.contains(imports.group(1))) {
                        violations.add(file + " -> " + imports.group(1));
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(), "业务实现应归所属模块：" + violations);
    }
}
