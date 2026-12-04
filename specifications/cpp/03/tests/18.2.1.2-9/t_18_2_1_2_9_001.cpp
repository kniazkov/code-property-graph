#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<double>::digits10 > 0);
    return 0;
}
