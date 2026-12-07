#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    assert(std::tolower('A', loc) == 'a');
    return 0;
}
