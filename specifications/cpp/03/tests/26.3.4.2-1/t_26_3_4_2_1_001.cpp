#include <cassert>
#include <valarray>

int main() {
    std::slice s(2, 4, 3);
    assert(s.start() == 2);
    assert(s.size() == 4);
    assert(s.stride() == 3);
    return 0;
}
