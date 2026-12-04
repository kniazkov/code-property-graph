#include <cassert>

template <class T = char> class String { public: T v; };

int main() {
    String<>* p = 0;
    assert(p == 0);
    return 0;
}
