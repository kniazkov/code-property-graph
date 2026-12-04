#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<double>::radix >= 2);
    return 0;
}
