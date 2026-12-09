#include <sstream>

int main() {
    std::stringbuf buf("xyz");
    return (buf.str() == "xyz") ? 0 : 1;
}
