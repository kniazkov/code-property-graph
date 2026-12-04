#include <cassert>

struct B { typedef int type; };
template <class T> typename T::type f(T) { return typename T::type(); }

int main() {
    assert(f(B()) == 0);
    return 0;
}
