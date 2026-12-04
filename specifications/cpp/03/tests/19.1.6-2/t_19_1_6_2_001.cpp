#include <cassert>
#include <stdexcept>

int main() {
    std::runtime_error e("message");
    assert(e.what() != 0);
    return 0;
}
