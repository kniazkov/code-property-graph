#include <cassert>

template <class T> T id(T x) { return x; }
template <> int id<int>(int x) { return x + 1; }
template int id<int>(int);

int main() {
    assert(id(1) == 2);
    return 0;
}
