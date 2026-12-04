#include <cassert>

template <class T> class Z {
public:
    void f() { }
};

int main() {
    Z<int> a;
    a.f();
    assert(true);
    return 0;
}
