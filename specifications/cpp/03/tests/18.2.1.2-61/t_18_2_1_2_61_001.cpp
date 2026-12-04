#include <cassert>
#include <limits>

int main() {
    bool t = std::numeric_limits<double>::tinyness_before;
    assert(t == true || t == false);
    return 0;
}
