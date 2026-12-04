#include <cassert>

struct T { int v; };

bool operator<(const T& a, const T& b) { return a.v < b.v; }

int main() {
    T a = { 1 };
    T b = { 2 };
    assert(a < b);
    assert(!(b < a));
    assert(!(a < a));
    return 0;
}
