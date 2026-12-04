#include <cassert>
#include <stdexcept>

int main() {
    std::out_of_range e("x");
    assert(e.what() != 0);
    return 0;
}
