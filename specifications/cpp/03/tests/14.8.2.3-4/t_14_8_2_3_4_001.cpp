#include <cassert>

struct A { template <class T> operator T***() { return 0; } };

int main() {
    A a;
    const int* const* const* p = a;
    (void)p;
    assert(true);
    return 0;
}
