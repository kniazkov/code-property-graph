#include <cassert>
#include <cstdlib>

int main() {
    int values[] = {-7, 7, -7, 7};
    int divisors[] = {2, -2, -2, 2};

    for (int i = 0; i < 4; ++i) {
        int a = values[i];
        int b = divisors[i];
        int r = a % b;
        assert((a / b) * b + r == a);
        assert(std::abs(r) < std::abs(b));
    }

    return 0;
}
