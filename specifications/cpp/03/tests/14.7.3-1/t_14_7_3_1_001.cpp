#include <cassert>

template <class T> class stream { };
template <> class stream<char> { public: int v; };

int main() {
    stream<char> s;
    s.v = 1;
    assert(s.v == 1);
    return 0;
}
