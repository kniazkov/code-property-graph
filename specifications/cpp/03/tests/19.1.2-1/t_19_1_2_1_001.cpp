#include <cassert>
#include <stdexcept>

int main() {
    std::domain_error e("x");
    assert(e.what() != 0);
    return 0;
}
