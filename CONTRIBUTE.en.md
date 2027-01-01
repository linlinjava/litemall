# Contribution Guidelines

Contributions of all kinds are welcome, including:

- Reporting bugs through Issues.
- Discussing business requirements or technical topics through Issues.
- Submitting Pull Requests.
- Providing feedback or improvements to the documentation.
- Any other meaningful contribution to the project.

Our development resources are limited, so we welcome everyone who would like to contribute and develop the project together.

The project's basic architecture has already been established, but it is not yet complete. We therefore encourage discussions about both technical and business aspects.

Before starting any collaboration, however, please take a moment to read the following thoughts.

## Project Philosophy

litemall is designed for small and medium-sized businesses rather than large internet companies. Therefore, its development philosophy focuses on being **small yet well-designed**.

- **Small** means simple technologies, a simple architecture, modest performance requirements, and business functionality that covers only the essential features.
- **Well-designed** means modern technologies, a clear and extensible architecture, a reasonable level of security, and business functionality that can be deployed and used directly.

For these reasons, the current litemall architecture is intentionally simple, and all three technology stacks use their basic features.

Despite this simplicity, the project has a relatively high learning curve:

- The project uses three technology stacks, each of which is relatively independent.
- The Spring Boot and vue-element-admin frameworks already depend on a considerable number of libraries.
- In addition to development technologies, the development process involves other areas such as environment configuration, version control, testing, logging, and deployment.

Therefore, before contributing new code or discussing business features, please consider the following questions:

### 1. Does the contribution introduce unnecessary complexity without providing corresponding benefits?

Since this project aims to be accessible to as many learners and users as possible, complexity is an important consideration.

If the complexity introduced is equal to or greater than the benefits it provides, whether the contribution should be accepted deserves further discussion.

### 2. Does the contribution introduce too many dependencies? Is each dependency really necessary?

If only a small part of a library is needed, could it be implemented through a simple utility class instead?

For example, some frameworks use Fastjson, while Spring Boot already uses Jackson by default. Unless there is a specific reason to use another library, contributors should prefer Jackson whenever possible.

### 3. Does the contribution blindly introduce too many advanced technologies? Can their adoption be postponed?

We encourage a cautious approach.

For example, introducing a caching solution requires learning the relevant libraries and dealing with potential issues that may arise during implementation.

Before version 2.0.0, there is generally no need to focus on performance optimization prematurely.

Similarly, Single Sign-On (SSO) is an essential feature in distributed architectures. However, the two backend services can currently use their own independent authentication mechanisms.

**Note:**

> This does not mean that new technologies are discouraged. Instead, we prefer a gradual and cautious approach to adopting them.
>
> In addition, the plan for adopting new technologies is to develop a separate distributed version based on a stable release of this project.

### 4. Is there already a technology serving the same purpose? Is introducing another alternative necessary?

We welcome such contributions.

For example, although the project already provides an admin dashboard built with Vue.js, an alternative admin dashboard using another frontend framework is also welcome.

This allows users with different technical backgrounds to choose their preferred technology. However, different versions should remain as synchronized as possible.

Similarly, the mini program already has several development frameworks available, while the current litemall mini program frontend still uses the original native mini program technology.

Therefore, contributions that refactor the mini program frontend using newer development frameworks are welcome.

In other words, this project aims to encourage **technical breadth rather than technical depth**, helping both contributors and other users explore and learn different technologies.

### 5. Small code contributions and documentation improvements are welcome.

Many open-source projects recommend keeping code contributions small and logically separated. This makes code reviews easier and allows reviewers to understand each change clearly.

Of course, if the contribution fixes spelling mistakes or similar issues, it is preferable to fix all occurrences of the same problem in a single commit.

Although the guidelines above may seem cautious about adopting new technologies, we still welcome discussions whenever users discover better technologies or identify a genuine need for them.

If developers disagree with some of these principles, they are also free to develop their own versions based on their preferred technology choices.

If you believe your implementation is better, you are welcome to submit its link to this project so that other developers can explore it.

## Business Features

The basic business features envisioned for this project have already been listed in the documentation.

If you would like to introduce advanced features, such as distribution or affiliate marketing functionality, we recommend developing them independently on top of this project.

If you believe that an essential business feature is missing, you can discuss it through an Issue or the QQ group so that it can be considered for future development.

However, we would especially appreciate direct code contributions that enrich and improve the existing core business functionality.

## Code Contributions

- There are currently no strict coding standards. More detailed guidelines will be added in the future.

## Issue Guidelines

- Before submitting an Issue, search the existing Issues to check whether a similar problem has already been reported.
- Provide as much detailed information as possible when submitting an Issue.
- It is recommended to submit Issues based on the latest version of the source code.