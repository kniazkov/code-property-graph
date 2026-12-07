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
    Eq b;
    a.v = 3;
    b.v = 3;
    assert(!(a != b));
    return 0;
}
