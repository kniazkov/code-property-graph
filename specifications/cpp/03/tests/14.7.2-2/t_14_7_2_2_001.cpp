#include <cassert>

template <class T> class Array { public: void mf() { } };
template class Array<char>;

int main() {
    Array<char> a;
    a.mf();
    assert(true);
    return 0;
}
