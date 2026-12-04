#include <cassert>
#include <stdexcept>

int main() {
    std::invalid_argument e("x");
    assert(e.what() != 0);
    return 0;
}
