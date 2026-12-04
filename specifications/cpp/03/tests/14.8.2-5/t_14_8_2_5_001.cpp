#include <cassert>

template <int> int f(int);
template <signed char> int f(int);

int main() {
    assert(true);
    return 0;
}
