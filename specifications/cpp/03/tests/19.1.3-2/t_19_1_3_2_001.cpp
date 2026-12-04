#include <cassert>
#include <stdexcept>

int main() {
    std::invalid_argument e("message");
    assert(e.what() != 0);
    return 0;
}
