#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<double>::infinity() >
           std::numeric_limits<double>::max());
    return 0;
}
