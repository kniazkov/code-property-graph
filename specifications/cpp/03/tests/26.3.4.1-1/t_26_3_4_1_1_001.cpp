#include <cassert>
#include <valarray>

int main() {
    std::slice s(3, 8, 2);
    assert(s.start() == 3);
    assert(s.size() == 8);
    assert(s.stride() == 2);
    return 0;
}
