#include <cassert>
#include <functional>

struct P {
    int x;
};

namespace std {
template <> struct less<P> {
    bool operator()(const P& a, const P& b) const { return a.x < b.x; }
};
}

int main() {
    P a = { 1 };
    P b = { 2 };
    assert(std::less<P>()(a, b));
    return 0;
}
