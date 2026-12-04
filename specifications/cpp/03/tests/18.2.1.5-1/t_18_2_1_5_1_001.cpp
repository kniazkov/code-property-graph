#include <cassert>
#include <limits>

struct X {
    bool operator==(const X&) const { return true; }
};

int main() {
    assert(std::numeric_limits<X>::epsilon() == X());
    assert(std::numeric_limits<X>::digits == 0);
    return 0;
}
