#include <cassert>
#include <utility>

struct Lt {
    int v;
};

bool operator<(const Lt& a, const Lt& b) {
    return a.v < b.v;
}

int main() {
    using namespace std::rel_ops;
    Lt a;
    a.v = 1;
    Lt b;
    b.v = 1;
    assert(a <= b);
    return 0;
}
