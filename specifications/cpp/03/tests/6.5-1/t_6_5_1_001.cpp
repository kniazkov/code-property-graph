#include <cassert>

int main() {
    int sum = 0;
    for (int i = 0; i < 3; i++) sum += i;
    assert(sum == 3);
    int n = 0;
    while (n < 2) n++;
    assert(n == 2);
    int m = 0;
    do { m++; } while (m < 2);
    assert(m == 2);
    return 0;
}
