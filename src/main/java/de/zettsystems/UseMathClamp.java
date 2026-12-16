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

import java.math.BigDecimal;
import java.util.List;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import org.jspecify.annotations.Nullable;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Option;
import org.openrewrite.Preconditions;
import org.openrewrite.Recipe;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.JavaTemplate;
import org.openrewrite.java.JavaVisitor;
import org.openrewrite.java.MethodMatcher;
import org.openrewrite.java.search.UsesJavaVersion;
import org.openrewrite.java.search.UsesMethod;
import org.openrewrite.java.tree.Expression;
import org.openrewrite.java.tree.Flag;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaType;

/**
 * Replaces {@code Math.max(lo, Math.min(hi, v))} and {@code Math.min(hi, Math.max(lo, v))}
 * with {@code Math.clamp(v, lo, hi)}.
 */
@Getter
@EqualsAndHashCode(callSuper = false)
public class UseMathClamp extends Recipe {
    private static final MethodMatcher MATH_MAX = new MethodMatcher("java.lang.Math max(..)");
    private static final MethodMatcher MATH_MIN = new MethodMatcher("java.lang.Math min(..)");

    @Option(displayName = "Also accept `static final` fields as bounds",
            description = "When `true`, a bound may be a `static final` field as well as a numeric literal. The recipe "
                    + "cannot compare the values of such fields, and `Math.clamp` throws an "
                    + "`IllegalArgumentException` if the lower bound is greater than the upper one, where the "
                    + "original expression returned a bound. Defaults to `false`.",
            example = "true",
            required = false)
    boolean alsoConstantFieldBounds;

    /**
     * Only rewrites expressions whose bounds are numeric literals.
     */
    public UseMathClamp() {
        this(false);
    }

    /**
     * Creates the recipe with an explicit option value.
     *
     * @param alsoConstantFieldBounds {@code true} to accept {@code static final} fields as bounds;
     *                                {@code null} is treated as {@code false}, because OpenRewrite passes
     *                                {@code null} for an optional option that was not configured.
     */
    public UseMathClamp(Boolean alsoConstantFieldBounds) {
        this.alsoConstantFieldBounds = Boolean.TRUE.equals(alsoConstantFieldBounds);
    }

    @Override
    public String getDisplayName() {
        //language=markdown
        return "Use `Math.clamp(v, lo, hi)` instead of nested `Math.max` and `Math.min`";
    }

    @Override
    public String getDescription() {
        //language=markdown
        return "Replaces `Math.max(lo, Math.min(hi, v))` and `Math.min(hi, Math.max(lo, v))`, in any argument order, "
                + "with `Math.clamp(v, lo, hi)`, available since Java 21 (Sonar `java:S6885`). By default both bounds "
                + "must be numeric literals with `lo <= hi`; then the result is the same for every `v` and the recipe "
                + "is a pure refactoring. Set `alsoConstantFieldBounds` to `true` to accept `static final` fields as "
                + "bounds as well. An expression whose result type would change, such as a `long` value between "
                + "two `int` bounds, is left alone.";
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        TreeVisitor<?, ExecutionContext> usesMaxOrMin =
                Preconditions.or(new UsesMethod<>(MATH_MAX), new UsesMethod<>(MATH_MIN));
        return Preconditions.check(Preconditions.and(new UsesJavaVersion<>(21), usesMaxOrMin),
                new JavaVisitor<ExecutionContext>() {
                    private final JavaTemplate clamp =
                            JavaTemplate.builder("Math.clamp(#{any()}, #{any()}, #{any()})").build();

                    @Override
                    public J visitMethodInvocation(J.MethodInvocation method, ExecutionContext ctx) {
                        J visited = super.visitMethodInvocation(method, ctx);
                        if (visited instanceof J.MethodInvocation outer) {
                            Clamp match = match(outer);
                            if (match != null) {
                                return clamp.apply(getCursor(), outer.getCoordinates().replace(),
                                        match.value(), match.lower(), match.upper());
                            }
                        }
                        return visited;
                    }
                });
    }

    private record Clamp(Expression value, Expression lower, Expression upper) {
    }

    // A bound and, for a literal, its value; a constant field has no value the recipe can read.
    private record Bound(Expression expression, @Nullable BigDecimal value) {
    }

    private @Nullable Clamp match(J.MethodInvocation outer) {
        boolean outerIsMax = MATH_MAX.matches(outer);
        if (!outerIsMax && !MATH_MIN.matches(outer)) {
            return null;
        }
        MethodMatcher innerMatcher = outerIsMax ? MATH_MIN : MATH_MAX;
        List<Expression> arguments = outer.getArguments();
        J.MethodInvocation inner;
        Expression outerBoundExpression;
        if (isCall(arguments.get(1), innerMatcher)) {
            inner = (J.MethodInvocation) arguments.get(1);
            outerBoundExpression = arguments.get(0);
        } else if (isCall(arguments.get(0), innerMatcher)) {
            inner = (J.MethodInvocation) arguments.get(0);
            outerBoundExpression = arguments.get(1);
        } else {
            return null;
        }
        Bound outerBound = bound(outerBoundExpression);
        Bound first = bound(inner.getArguments().get(0));
        Bound second = bound(inner.getArguments().get(1));
        // Exactly one argument of the inner call must be a bound, the other is the value.
        if (outerBound == null || (first == null) == (second == null)) {
            return null;
        }
        Bound innerBound = first != null ? first : second;
        Expression value = inner.getArguments().get(first != null ? 1 : 0);
        Bound lower = outerIsMax ? outerBound : innerBound;
        Bound upper = outerIsMax ? innerBound : outerBound;
        if (!isOrdered(lower, upper) || !keepsResultType(value, lower.expression(), upper.expression())) {
            return null;
        }
        return new Clamp(value, lower.expression(), upper.expression());
    }

    private static boolean isCall(Expression expression, MethodMatcher matcher) {
        return expression instanceof J.MethodInvocation invocation && matcher.matches(invocation);
    }

    private @Nullable Bound bound(Expression expression) {
        BigDecimal literal = literalValue(expression);
        if (literal != null) {
            return new Bound(expression, literal);
        }
        return alsoConstantFieldBounds && isConstantField(expression) ? new Bound(expression, null) : null;
    }

    private static @Nullable BigDecimal literalValue(Expression expression) {
        if (expression instanceof J.Unary unary && unary.getOperator() == J.Unary.Type.Negative) {
            BigDecimal operand = literalValue(unary.getExpression());
            return operand == null ? null : operand.negate();
        }
        if (expression instanceof J.Literal literal && literal.getValue() instanceof Number number) {
            return new BigDecimal(number.toString());
        }
        return null;
    }

    private static boolean isConstantField(Expression expression) {
        JavaType.Variable field = null;
        if (expression instanceof J.Identifier identifier) {
            field = identifier.getFieldType();
        } else if (expression instanceof J.FieldAccess fieldAccess) {
            field = fieldAccess.getName().getFieldType();
        }
        return field != null && field.hasFlags(Flag.Static, Flag.Final);
    }

    // With two literals the order is checked; Math.clamp throws where the original returned a bound.
    private static boolean isOrdered(Bound lower, Bound upper) {
        BigDecimal low = lower.value();
        BigDecimal high = upper.value();
        return low == null || high == null || low.compareTo(high) <= 0;
    }

    // A long value between two int bounds is the one combination that changes the result type: the
    // clamp overload for it returns an int, the nested max and min a long. Every other combination of
    // numeric types resolves to an overload with the original result type.
    private static boolean keepsResultType(Expression value, Expression lower, Expression upper) {
        JavaType valueType = value.getType();
        JavaType lowerType = lower.getType();
        JavaType upperType = upper.getType();
        if (!isNumeric(valueType) || !isNumeric(lowerType) || !isNumeric(upperType)) {
            return false;
        }
        return valueType != JavaType.Primitive.Long
                || lowerType == JavaType.Primitive.Long || upperType == JavaType.Primitive.Long
                || isFloatingPoint(lowerType) || isFloatingPoint(upperType);
    }

    private static boolean isNumeric(@Nullable JavaType type) {
        return type == JavaType.Primitive.Int || type == JavaType.Primitive.Long
                || type == JavaType.Primitive.Short || type == JavaType.Primitive.Byte
                || isFloatingPoint(type);
    }

    private static boolean isFloatingPoint(@Nullable JavaType type) {
        return type == JavaType.Primitive.Double || type == JavaType.Primitive.Float;
    }
}
