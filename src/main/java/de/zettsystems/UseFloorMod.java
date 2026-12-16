/*
 * Copyright 2023 the original author or authors.
 * <p>
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * <p>
 * https://www.apache.org/licenses/LICENSE-2.0
 * <p>
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package de.zettsystems;

import org.jspecify.annotations.Nullable;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Preconditions;
import org.openrewrite.Recipe;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.JavaTemplate;
import org.openrewrite.java.JavaVisitor;
import org.openrewrite.java.MethodMatcher;
import org.openrewrite.java.search.UsesMethod;
import org.openrewrite.java.tree.Expression;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaType;

/**
 * Replaces {@code Math.abs(x) % n} and {@code Math.abs(x % n)} with {@code Math.floorMod(x, n)}.
 */
public class UseFloorMod extends Recipe {
    private static final MethodMatcher MATH_ABS_INT = new MethodMatcher("java.lang.Math abs(int)");
    private static final MethodMatcher MATH_ABS_LONG = new MethodMatcher("java.lang.Math abs(long)");

    /**
     * Creates the recipe; it takes no options.
     */
    public UseFloorMod() {
        // No options: OpenRewrite instantiates the recipe through this constructor.
    }

    @Override
    public String getDisplayName() {
        //language=markdown
        return "Use `Math.floorMod(x, n)` instead of `Math.abs(x) % n` or `Math.abs(x % n)`";
    }

    @Override
    public String getDescription() {
        //language=markdown
        return "`Math.abs(x) % n` is the usual way to derive a bucket index from a hash code, and it is wrong: "
                + "`Math.abs(Integer.MIN_VALUE)` overflows back to `Integer.MIN_VALUE`, so the expression can still "
                + "return a negative index. `Math.abs(x % n)` avoids the overflow but folds negative input onto "
                + "the positive range instead of wrapping it. `Math.floorMod(x, n)` is non-negative for every input "
                + "and a positive `n`. Note that the forms differ for negative `x` — `Math.abs(-7) % 3` and "
                + "`Math.abs(-7 % 3)` are `1`, `Math.floorMod(-7, 3)` is `2` — so this recipe is a fix, not a pure "
                + "refactoring. Apply it where the intent is a bucket index. A `long` dividend with an `int` divisor "
                + "is left alone, because `Math.floorMod(long, int)` returns an `int`.";
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        TreeVisitor<?, ExecutionContext> usesMathAbs =
                Preconditions.or(new UsesMethod<>(MATH_ABS_INT), new UsesMethod<>(MATH_ABS_LONG));
        return Preconditions.check(usesMathAbs, new JavaVisitor<ExecutionContext>() {
            private final JavaTemplate floorMod = JavaTemplate.builder("Math.floorMod(#{any()}, #{any()})").build();

            // Math.abs(x) % n
            @Override
            public J visitBinary(J.Binary binary, ExecutionContext ctx) {
                if (binary.getOperator() == J.Binary.Type.Modulo
                        && binary.getLeft() instanceof J.MethodInvocation abs
                        && isMathAbs(abs)) {
                    Expression dividend = abs.getArguments().get(0);
                    if (isReplaceable(dividend, binary.getRight())) {
                        return floorMod.apply(getCursor(), binary.getCoordinates().replace(),
                                dividend, binary.getRight());
                    }
                }
                return super.visitBinary(binary, ctx);
            }

            // Math.abs(x % n)
            @Override
            public J visitMethodInvocation(J.MethodInvocation method, ExecutionContext ctx) {
                if (isMathAbs(method)
                        && method.getArguments().get(0) instanceof J.Binary modulo
                        && modulo.getOperator() == J.Binary.Type.Modulo
                        && isReplaceable(modulo.getLeft(), modulo.getRight())) {
                    return floorMod.apply(getCursor(), method.getCoordinates().replace(),
                            modulo.getLeft(), modulo.getRight());
                }
                return super.visitMethodInvocation(method, ctx);
            }

            private boolean isMathAbs(J.MethodInvocation method) {
                return MATH_ABS_INT.matches(method) || MATH_ABS_LONG.matches(method);
            }

            // Both operands integral, and the result keeps the type of the original expression:
            // Math.floorMod(long, int) returns int where `long % int` is a long.
            private boolean isReplaceable(Expression dividend, Expression divisor) {
                JavaType dividendType = dividend.getType();
                JavaType divisorType = divisor.getType();
                return isIntegral(dividendType) && isIntegral(divisorType)
                        && (dividendType != JavaType.Primitive.Long || divisorType == JavaType.Primitive.Long);
            }

            private boolean isIntegral(@Nullable JavaType type) {
                return type == JavaType.Primitive.Int || type == JavaType.Primitive.Long
                        || type == JavaType.Primitive.Short || type == JavaType.Primitive.Byte;
            }
        });
    }
}
