#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<double>::has_infinity);
    return 0;
}
