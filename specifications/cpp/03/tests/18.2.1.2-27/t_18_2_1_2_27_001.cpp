#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<double>::max_exponent > 0);
    return 0;
}
