#include <cassert>

template <class T> T f(int) { return T(); }
template <class T, class U> T f(U) { return T(); }

int main() {
    int r = f<int>(1);
    assert(r == 0);
    return 0;
}
