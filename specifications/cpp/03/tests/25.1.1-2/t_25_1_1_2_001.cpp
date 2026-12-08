#include <algorithm>
#include <cassert>

struct Counter {
    int n;
    Counter() : n(0) {}
    void operator()(int) { ++n; }
};

int main() {
    int a[3] = {1, 2, 3};
    Counter c = std::for_each(a, a + 3, Counter());
    assert(c.n == 3);
    return 0;
}
