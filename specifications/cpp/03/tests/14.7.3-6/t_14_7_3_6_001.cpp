#include <cassert>

template <class T> class Array { };
template <class T> void sort(Array<T>&) { }

template <> void sort<>(Array<char*>&) { }

int main() {
    Array<char*> v;
    sort(v);
    assert(true);
    return 0;
}
