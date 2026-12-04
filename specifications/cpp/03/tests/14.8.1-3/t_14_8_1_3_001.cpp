#include <cassert>

template <class X, class Y, class Z> X f(Y, Z) { return X(); }

int main() {
    f<int, char*, double>("aa", 3.0);
    assert(true);
    return 0;
}
