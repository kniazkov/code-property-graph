#include <algorithm>
#include <cassert>

void add_one(int& x) { ++x; }

int main() {
    int a[3] = {1, 2, 3};
    std::for_each(a, a + 3, add_one);
    assert(a[0] == 2);
    assert(a[1] == 3);
    assert(a[2] == 4);
    return 0;
}
