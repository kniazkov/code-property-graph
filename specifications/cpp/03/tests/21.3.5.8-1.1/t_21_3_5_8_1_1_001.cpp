#include <string>

int main() {
    std::string first("first");
    std::string second("second");
    first.swap(second);
    return first == "second" && second == "first" ? 0 : 1;
}
