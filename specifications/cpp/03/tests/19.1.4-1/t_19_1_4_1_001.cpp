#include <cassert>
#include <stdexcept>

int main() {
    std::length_error e("x");
    assert(e.what() != 0);
    return 0;
}
