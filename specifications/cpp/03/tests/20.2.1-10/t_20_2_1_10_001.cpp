#include <cassert>
#include <utility>

struct V {
    int v;
};

bool operator==(const V& a, const V& b) {
    return a.v == b.v;
}

bool operator<(const V& a, const V& b) {
    return a.v < b.v;
}

int main() {
    using namespace std::rel_ops;
    V a;
    a.v = 1;
    V b;
    b.v = 2;
    assert(a != b);
    assert(b > a);
    assert(a <= b);
    assert(b >= a);
    return 0;
}
