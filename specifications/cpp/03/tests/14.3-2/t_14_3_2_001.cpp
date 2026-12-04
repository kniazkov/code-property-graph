#include <cassert>

template <class T> int f() { return 1; }
template <int I> int f() { return 2; }

int main() {
    assert(f<int()>() == 1);
    return 0;
}
