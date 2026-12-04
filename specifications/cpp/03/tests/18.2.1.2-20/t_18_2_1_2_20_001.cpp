#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<double>::epsilon() > 0.0);
    return 0;
}
