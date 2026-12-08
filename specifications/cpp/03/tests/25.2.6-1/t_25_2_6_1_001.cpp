#include <algorithm>
#include <cassert>

int counter = 0;
int next() { return ++counter; }

int main() {
    int a[3] = {0, 0, 0};
    std::generate(a, a + 3, next);
    assert(a[0] == 1);
    assert(a[1] == 2);
    assert(a[2] == 3);
    return 0;
}
