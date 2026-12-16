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

import org.junit.jupiter.api.Test;
import org.openrewrite.test.RecipeSpec;
import org.openrewrite.test.RewriteTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.openrewrite.java.Assertions.java;
import static org.openrewrite.java.Assertions.javaVersion;
import static org.openrewrite.java.Assertions.version;

class UseMathClampTest implements RewriteTest {

    @Override
    public void defaults(RecipeSpec spec) {
        spec.recipe(new UseMathClamp()).allSources(source -> source.markers(javaVersion(25)));
    }

    @Test
    void replacesMaxOfMin() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  int limit(int v) {
                      return Math.max(0, Math.min(10, v));
                  }
              }
              """,
            """
              class Test {
                  int limit(int v) {
                      return Math.clamp(v, 0, 10);
                  }
              }
              """
          )
        );
    }

    @Test
    void replacesMinOfMax() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  int limit(int v) {
                      return Math.min(10, Math.max(0, v));
                  }
              }
              """,
            """
              class Test {
                  int limit(int v) {
                      return Math.clamp(v, 0, 10);
                  }
              }
              """
          )
        );
    }

    @Test
    void replacesInAnyArgumentOrder() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  int limit(int v) {
                      return Math.max(Math.min(v, 10), 0);
                  }
              }
              """,
            """
              class Test {
                  int limit(int v) {
                      return Math.clamp(v, 0, 10);
                  }
              }
              """
          )
        );
    }

    @Test
    void replacesDoubleBounds() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  double ratio(double r) {
                      return Math.max(0.0, Math.min(1.0, r));
                  }
              }
              """,
            """
              class Test {
                  double ratio(double r) {
                      return Math.clamp(r, 0.0, 1.0);
                  }
              }
              """
          )
        );
    }

    @Test
    void replacesNegativeLiteralBound() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  int limit(int v) {
                      return Math.max(-5, Math.min(5, v));
                  }
              }
              """,
            """
              class Test {
                  int limit(int v) {
                      return Math.clamp(v, -5, 5);
                  }
              }
              """
          )
        );
    }

    @Test
    void replacesComplexValue() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  int limit(int a, int b) {
                      return Math.max(0, Math.min(100, a - b));
                  }
              }
              """,
            """
              class Test {
                  int limit(int a, int b) {
                      return Math.clamp(a - b, 0, 100);
                  }
              }
              """
          )
        );
    }

    @Test
    void replacesLongValueWithLongBound() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  long limit(long v) {
                      return Math.max(0L, Math.min(10L, v));
                  }
              }
              """,
            """
              class Test {
                  long limit(long v) {
                      return Math.clamp(v, 0L, 10L);
                  }
              }
              """
          )
        );
    }

    @Test
    void replacesNestedClamps() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  int limit(int v, int w) {
                      return Math.max(0, Math.min(10, v)) + Math.min(5, Math.max(1, w));
                  }
              }
              """,
            """
              class Test {
                  int limit(int v, int w) {
                      return Math.clamp(v, 0, 10) + Math.clamp(w, 1, 5);
                  }
              }
              """
          )
        );
    }

    @Test
    void keepsUnorderedLiteralBounds() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  int limit(int v) {
                      return Math.max(10, Math.min(0, v));
                  }
              }
              """
          )
        );
    }

    @Test
    void keepsLongValueBetweenIntBounds() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  long limit(long v) {
                      return Math.max(0, Math.min(10, v));
                  }
              }
              """
          )
        );
    }

    @Test
    void keepsVariableBounds() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  int limit(int v, int lo, int hi) {
                      return Math.max(lo, Math.min(hi, v));
                  }
              }
              """
          )
        );
    }

    @Test
    void keepsTwoLiteralsInTheInnerCall() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  int limit() {
                      return Math.max(0, Math.min(5, 10));
                  }
              }
              """
          )
        );
    }

    @Test
    void keepsPlainMax() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  int larger(int a, int b) {
                      return Math.max(a, Math.min(b, a));
                  }
              }
              """
          )
        );
    }

    @Test
    void keepsMaxOfMax() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  int limit(int v) {
                      return Math.max(0, Math.max(10, v));
                  }
              }
              """
          )
        );
    }

    @Test
    void keepsCharBounds() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  int limit(char c) {
                      return Math.max('a', Math.min('z', c));
                  }
              }
              """
          )
        );
    }

    @Test
    void keepsConstantFieldBoundsByDefault() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  static final int MAX = 10;

                  int limit(int v) {
                      return Math.max(0, Math.min(MAX, v));
                  }
              }
              """
          )
        );
    }

    @Test
    void replacesConstantFieldBoundsWhenEnabled() {
        rewriteRun(
          spec -> spec.recipe(new UseMathClamp(true)),
          // language=java
          java(
            """
              class Test {
                  static final int MAX = 10;

                  int limit(int v) {
                      return Math.max(0, Math.min(MAX, v));
                  }
              }
              """,
            """
              class Test {
                  static final int MAX = 10;

                  int limit(int v) {
                      return Math.clamp(v, 0, MAX);
                  }
              }
              """
          )
        );
    }

    @Test
    void replacesQualifiedConstantFieldBoundsWhenEnabled() {
        rewriteRun(
          spec -> spec.recipe(new UseMathClamp(true)),
          // language=java
          java(
            """
              class Test {
                  static final int MIN = 1;

                  int limit(int v) {
                      return Math.min(Integer.MAX_VALUE, Math.max(Test.MIN, v));
                  }
              }
              """,
            """
              class Test {
                  static final int MIN = 1;

                  int limit(int v) {
                      return Math.clamp(v, Test.MIN, Integer.MAX_VALUE);
                  }
              }
              """
          )
        );
    }

    @Test
    void keepsNonFinalFieldBoundsWhenEnabled() {
        rewriteRun(
          spec -> spec.recipe(new UseMathClamp(true)),
          // language=java
          java(
            """
              class Test {
                  static int max = 10;

                  int limit(int v) {
                      return Math.max(0, Math.min(max, v));
                  }
              }
              """
          )
        );
    }

    @Test
    void keepsCodeBelowJava21() {
        rewriteRun(
          // language=java
          version(java(
            """
              class Test {
                  int limit(int v) {
                      return Math.max(0, Math.min(10, v));
                  }
              }
              """
          ), 17)
        );
    }

    @Test
    void replacesFloatBounds() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  float scale(float f) {
                      return Math.max(0f, Math.min(1f, f));
                  }
              }
              """,
            """
              class Test {
                  float scale(float f) {
                      return Math.clamp(f, 0f, 1f);
                  }
              }
              """
          )
        );
    }

    @Test
    void replacesShortValue() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  int limit(short s) {
                      return Math.max(0, Math.min(10, s));
                  }
              }
              """,
            """
              class Test {
                  int limit(short s) {
                      return Math.clamp(s, 0, 10);
                  }
              }
              """
          )
        );
    }

    @Test
    void replacesLongValueWithDoubleBounds() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  double share(long count) {
                      return Math.max(0.0, Math.min(1.0, count));
                  }
              }
              """,
            """
              class Test {
                  double share(long count) {
                      return Math.clamp(count, 0.0, 1.0);
                  }
              }
              """
          )
        );
    }

    @Test
    void replacesLongValueWithOneLongBound() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  long limit(long v) {
                      return Math.max(0, Math.min(10L, v));
                  }
              }
              """,
            """
              class Test {
                  long limit(long v) {
                      return Math.clamp(v, 0, 10L);
                  }
              }
              """
          )
        );
    }

    @Test
    void replacesInsideAnotherMathCall() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  int limit(int v) {
                      return Math.abs(Math.max(0, Math.min(10, v)));
                  }
              }
              """,
            """
              class Test {
                  int limit(int v) {
                      return Math.abs(Math.clamp(v, 0, 10));
                  }
              }
              """
          )
        );
    }

    @Test
    void keepsBoxedValue() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  int limit(Integer v) {
                      return Math.max(0, Math.min(10, v));
                  }
              }
              """
          )
        );
    }

    @Test
    void keepsNegatedVariableBound() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  int limit(int v, int limit) {
                      return Math.max(-limit, Math.min(10, v));
                  }
              }
              """
          )
        );
    }

    @Test
    void keepsAUnaryPlusBound() {
        rewriteRun(
          // language=java
          java(
            """
              class Test {
                  int limit(int v) {
                      return Math.max(+0, Math.min(10, v));
                  }
              }
              """
          )
        );
    }

    @Test
    void keepsMethodCallBoundsWhenEnabled() {
        rewriteRun(
          spec -> spec.recipe(new UseMathClamp(true)),
          // language=java
          java(
            """
              import java.util.List;

              class Test {
                  int index(List<String> list, int v) {
                      return Math.max(0, Math.min(list.size(), v));
                  }
              }
              """
          )
        );
    }

    @Test
    void isPartOfTheZettSystemsRecipesComposite() {
        rewriteRun(
          spec -> spec.recipeFromResource("/META-INF/rewrite/rewrite.yml", "de.zettsystems.ZettSystemsRecipes"),
          // language=java
          java(
            """
              class Test {
                  int limit(int v) {
                      return Math.max(0, Math.min(10, v));
                  }
              }
              """,
            """
              class Test {
                  int limit(int v) {
                      return Math.clamp(v, 0, 10);
                  }
              }
              """
          )
        );
    }

    @Test
    void treatsAMissingOptionAsFalse() {
        assertThat(new UseMathClamp(null)).isEqualTo(new UseMathClamp());
    }
}
