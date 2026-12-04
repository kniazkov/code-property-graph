#include <cassert>

template <int I> void f(int) { }
template <int I> void f(int);

int main() {
    f<1>(0);
    assert(true);
    return 0;
}
