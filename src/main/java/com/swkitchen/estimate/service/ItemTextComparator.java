package com.swkitchen.estimate.service;

import java.util.Comparator;

final class ItemTextComparator implements Comparator<String> {

    @Override
    public int compare(String left, String right) {
        int i = 0;
        int j = 0;
        while (i < left.length() && j < right.length()) {
            if (isDigit(left.charAt(i)) && isDigit(right.charAt(j))) {
                int leftEnd = numberEnd(left, i);
                int rightEnd = numberEnd(right, j);
                String a = significantDigits(left, i, leftEnd);
                String b = significantDigits(right, j, rightEnd);
                int order = Integer.compare(a.length(), b.length());
                if (order != 0) {
                    return order;
                }
                order = a.compareTo(b);
                if (order != 0) {
                    return order;
                }
                i = leftEnd;
                j = rightEnd;
            } else {
                int order = Character.compare(left.charAt(i++), right.charAt(j++));
                if (order != 0) {
                    return order;
                }
            }
        }
        // 앞의 0 개수는 뒤에 이어지는 글자와 숫자까지 모두 같을 때만 순서에 영향을 준다
        int remaining = Integer.compare(left.length() - i, right.length() - j);
        return remaining != 0 ? remaining : left.compareTo(right);
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static int numberEnd(String text, int start) {
        int end = start;
        while (end < text.length() && isDigit(text.charAt(end))) {
            end++;
        }
        return end;
    }

    private static String significantDigits(String text, int start, int end) {
        while (start < end && text.charAt(start) == '0') {
            start++;
        }
        return text.substring(start, end);
    }
}
