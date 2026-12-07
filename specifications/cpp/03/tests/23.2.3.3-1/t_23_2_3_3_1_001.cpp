#include <cassert>
#include <stack>
#include <vector>

int main() {
    std::stack<int, std::vector<int> > s;
    s.push(1);
    s.push(2);
    assert(s.top() == 2);
    s.pop();
    assert(s.top() == 1);
    return 0;
}
