#include <cassert>
#include <utility>

struct Eq {
    int v;
};

bool operator==(const Eq& a, const Eq& b) {
    return a.v == b.v;
}

int main() {
    using namespace std::rel_ops;
    Eq a;
    a.v = 1;
    Eq b;
    b.v = 2;
    assert(a != b);
    return 0;
}
