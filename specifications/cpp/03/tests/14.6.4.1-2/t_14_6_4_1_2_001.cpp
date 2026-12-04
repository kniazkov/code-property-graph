#include <cassert>

template <class T> T f(T x = T(1)) { return x; }

int main() {
    assert(f<int>() == 1);
    return 0;
}
