#include <cassert>

struct A { template <class T> operator T*() { return 0; } };

int main() {
    A a;
    const int* p = a;
    assert(p == 0);
    return 0;
}
