#include <cassert>
#include <valarray>

int main() {
    std::slice s(1, 3, 2);
    assert(s.start() == 1);
    assert(s.size() == 3);
    assert(s.stride() == 2);
    return 0;
}
