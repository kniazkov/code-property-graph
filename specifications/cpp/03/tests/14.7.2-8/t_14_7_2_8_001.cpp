#include <cassert>

class C {
private:
    struct P { };
public:
    template <class T> struct M { };
};

template <class T> struct A { };

template class A<C::P>;

int main() {
    assert(true);
    return 0;
}
