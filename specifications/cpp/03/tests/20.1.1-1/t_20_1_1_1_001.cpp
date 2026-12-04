#include <cassert>

struct T { int v; };

bool operator==(const T& a, const T& b) { return a.v == b.v; }

int main() {
    T a = { 1 };
    T b = { 1 };
    T c = { 1 };
    assert(a == a);
    assert(a == b);
    assert(b == a);
    assert(a == b && b == c && a == c);
    return 0;
}
