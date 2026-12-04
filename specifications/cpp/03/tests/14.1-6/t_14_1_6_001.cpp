#include <cassert>

template <int N> struct A {
    int get() const { return N; }
};

int main() {
    A<7> a;
    assert(a.get() == 7);
    return 0;
}
