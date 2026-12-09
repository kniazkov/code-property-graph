#include <sstream>

int main() {
    std::ostringstream os("abc");
    std::stringbuf* b = os.rdbuf();
    return (b != 0 && b->str() == "abc") ? 0 : 1;
}
