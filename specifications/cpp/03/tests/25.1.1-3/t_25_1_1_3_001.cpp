#include <algorithm>
#include <cassert>

struct Counter {
    int n;
    Counter() : n(0) {}
    void operator()(int) { ++n; }
};

int main() {
    int a[4] = {1, 2, 3, 4};
    Counter c = std::for_each(a, a + 4, Counter());
    assert(c.n == 4);
    return 0;
}
