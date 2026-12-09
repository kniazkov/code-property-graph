#include <sstream>

int main() {
    std::istringstream is("a");
    int c = is.peek();
    return (c == 'a' && is.peek() == 'a') ? 0 : 1;
}
