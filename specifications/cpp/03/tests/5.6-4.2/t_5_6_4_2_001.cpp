#include <cassert>

int main() {
    int values[] = {0, 1, 7, 42, -7, -42};
    int divisors[] = {1, 2, 3, 5, 2, 5};

    for (int i = 0; i < 6; ++i) {
        int a = values[i];
        int b = divisors[i];
        assert((a / b) * b + a % b == a);
    }

    return 0;
}
