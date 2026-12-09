#include <sstream>

int main() {
    std::istringstream is("z");
    char c = 0;
    is.get(c);
    return (c == 'z') ? 0 : 1;
}
