#include <sstream>

int main() {
    std::stringbuf buf;
    std::streambuf* b = &buf;
    return (b != 0) ? 0 : 1;
}
