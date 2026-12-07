#include <cassert>
#include <locale>

int main() {
    {
        std::locale loc;
    }
    assert(true);
    return 0;
}
