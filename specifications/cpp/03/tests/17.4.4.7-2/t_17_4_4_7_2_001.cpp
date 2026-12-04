#include <cassert>
#include <stdexcept>

int main() {
    std::runtime_error e("x");
    std::exception& base = e;
    assert(base.what() != 0);
    return 0;
}
