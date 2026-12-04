#include <cassert>
#include <stdexcept>

int main() {
    std::logic_error e("message");
    assert(e.what() != 0);
    return 0;
}
