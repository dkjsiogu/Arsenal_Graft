package com.arsenalgraft.rule;

import javax.annotation.Nonnull;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * 规则解析失败。带 JSON 路径,让数据包作者能直接定位到出错的那一格,而不是只看到一句
 * "解析改造模板失败"。
 *
 * <p>解析器用 {@link Frame} 在下降时压栈,抛出时把路径拼成
 * {@code rules[2].then[0].multiply_event.mul[1]} 这种形式。</p>
 */
public final class RuleParseException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String path;

    public RuleParseException(@Nonnull String path, @Nonnull String message) {
        super(path.isEmpty() ? message : path + ": " + message);
        this.path = path;
    }

    @Nonnull
    public String path() {
        return path;
    }

    /**
     * 解析期的路径栈。解析器进入一个字段/下标时 push,离开时 pop;
     * 出错时 {@link #fail} 把当前路径带进异常。
     */
    public static final class Frame {

        private final Deque<String> segments = new ArrayDeque<>();

        public void pushField(@Nonnull String field) {
            segments.addLast("." + field);
        }

        public void pushIndex(int index) {
            segments.addLast("[" + index + "]");
        }

        public void pop() {
            segments.pollLast();
        }

        @Nonnull
        public String path() {
            StringBuilder builder = new StringBuilder();
            for (String segment : segments) {
                builder.append(segment);
            }
            // 去掉最前面的点,让路径读作 rules[0].then 而不是 .rules[0].then
            return builder.length() > 0 && builder.charAt(0) == '.'
                    ? builder.substring(1)
                    : builder.toString();
        }

        @Nonnull
        public RuleParseException fail(@Nonnull String message) {
            return new RuleParseException(path(), message);
        }
    }
}
