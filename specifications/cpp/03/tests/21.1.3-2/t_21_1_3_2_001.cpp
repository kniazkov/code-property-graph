#include <cassert>
#include <string>

int main() {
    assert(std::char_traits<char>::length("abc") == 3);
    return 0;
}
