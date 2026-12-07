#include <cassert>
#include <locale>

int main() {
    assert(std::ctype<char>::table_size >= 256);
    return 0;
}
